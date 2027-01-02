package com.erp.modules.notifications.service;

import com.erp.modules.ar.domain.entity.ArInvoice;
import com.erp.modules.ar.repository.ArInvoiceRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.notifications.domain.entity.NotificationScanMarker;
import com.erp.modules.notifications.repository.NotificationScanMarkerRepository;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Time-based notification scanner — invoice-overdue, low-stock (ADR-0024 D-7) and
 * near-expiry (ADR-0083).
 *
 * <p>Mirrors the {@code DomainEventDispatcher}'s {@code @Scheduled} pattern.
 * Runs per company on an hourly cadence (configurable via {@code erp.notifications.scanner.cron}).
 * Never writes to source tables (stock_on_hand / ar_invoices) — dedup state lives here.
 *
 * <p><b>Transactions.</b> Each notice is raised in its own transaction together with its scan
 * marker(s), opened explicitly with a {@link TransactionTemplate}. {@code @Transactional} on the
 * scan methods did not work: {@link #scan()} calls them on {@code this}, which bypasses the Spring
 * proxy, so {@link NotificationRaiser#raise} (MANDATORY) refused every notice. One transaction per
 * notice also means one failure cannot undo the others, and a second instance running the same scan
 * loses on the marker's unique key and rolls its duplicate back (BR-NOTIF-08).
 *
 * <p><b>Volume.</b> When a scan finds more than {@link #MAX_SINGLE_NOTICES} new conditions for the
 * same audience it raises one summary notice for all of them, so a first scan over old data (or a
 * large stock count) does not bury the inbox.
 */
@Component
public class NotificationScanner {

    private static final Logger log = LoggerFactory.getLogger(NotificationScanner.class);

    static final String TYPE_INVOICE_OVERDUE = "INVOICE_OVERDUE";
    static final String TYPE_LOW_STOCK       = "LOW_STOCK";
    static final String PERM_AR_VIEW         = "AR.VIEW";
    static final String PERM_STOCK_VIEW      = "STOCK.VIEW";
    static final String TYPE_NEAR_EXPIRY     = "NEAR_EXPIRY";
    static final String PERM_EXPIRY_VIEW     = "INVENTORY.EXPIRY.VIEW";

    static final String TYPE_SHIFT_LEFT_OPEN = "SHIFT_LEFT_OPEN";
    static final String PERM_SESSION_RECONCILE = "POS.SESSION.RECONCILE";

    /** A shift open longer than this was forgotten. The POS Sessions screen uses the same figure. */
    static final Duration SHIFT_LEFT_OPEN_AFTER = Duration.ofHours(24);

    /** Above this many new conditions in one group, a scan sends one summary instead. */
    static final int MAX_SINGLE_NOTICES = 5;

    private static final DateTimeFormatter EXPIRY_DATE =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final CompanyRepository                companies;
    private final ArInvoiceRepository              arInvoices;
    private final StockOnHandRepository            stockOnHand;
    private final NotificationScanMarkerRepository markers;
    private final NotificationRaiser               raiser;
    private final NotificationNames            names;
    private final CompanyCalendar                  calendar;
    private final TransactionTemplate              tx;
    private final NearExpiryQuery                  nearExpiry;
    private final ShiftLeftOpenQuery               shiftsLeftOpen;

    public NotificationScanner(CompanyRepository companies,
                                ArInvoiceRepository arInvoices,
                                StockOnHandRepository stockOnHand,
                                NotificationScanMarkerRepository markers,
                                NotificationRaiser raiser,
                                NotificationNames names,
                                CompanyCalendar calendar,
                                PlatformTransactionManager transactionManager,
                                NearExpiryQuery nearExpiry,
                                ShiftLeftOpenQuery shiftsLeftOpen) {
        this.shiftsLeftOpen = shiftsLeftOpen;
        this.nearExpiry  = nearExpiry;
        this.companies   = companies;
        this.arInvoices  = arInvoices;
        this.stockOnHand = stockOnHand;
        this.markers     = markers;
        this.raiser      = raiser;
        this.names       = names;
        this.calendar    = calendar;
        this.tx          = new TransactionTemplate(transactionManager);
    }

    /** Default hourly scan. Override with {@code erp.notifications.scanner.cron} (OQ-NOTIF-06). */
    @Scheduled(cron = "${erp.notifications.scanner.cron:0 0 * * * *}")
    public void scan() {
        List<Long> companyIds = companies.findAll()
                .stream().map(c -> c.getId()).toList();
        for (Long companyId : companyIds) {
            runScan(companyId, TYPE_INVOICE_OVERDUE, this::scanOverdue);
            runScan(companyId, TYPE_LOW_STOCK, this::scanLowStock);
            runScan(companyId, TYPE_NEAR_EXPIRY, this::scanNearExpiry);
            runScan(companyId, TYPE_SHIFT_LEFT_OPEN, this::scanShiftsLeftOpen);
        }
    }

    /** One scan of one company, as SYSTEM; a failure is logged and never stops the other scans. */
    private void runScan(Long companyId, String typeKey, Consumer<Long> scan) {
        RequestContext.Principal previous = RequestContext.get();
        RequestContext.set(RequestContext.Principal.system(companyId, null));
        try {
            scan.accept(companyId);
        } catch (Exception ex) {
            log.error("NotificationScanner: {} scan failed for company={}: {}",
                      typeKey, companyId, ex.getMessage(), ex);
        } finally {
            if (previous == null) {
                RequestContext.clear();
            } else {
                RequestContext.set(previous);
            }
        }
    }

    // -----------------------------------------------------------------------
    // Invoice-overdue scanner (D-7)
    // -----------------------------------------------------------------------

    void scanOverdue(Long companyId) {
        LocalDate today = calendar.today(companyId);
        Map<String, NotificationScanMarker> known = markersByKey(companyId, TYPE_INVOICE_OVERDUE);
        // Once overdue = once notified, so any marker means "already told" (BR-NOTIF-08).
        List<ArInvoice> fresh = arInvoices.findOverdueByCompany(companyId, today).stream()
                .filter(i -> !known.containsKey(i.getUid()))
                .toList();
        if (fresh.isEmpty()) {
            return;
        }

        if (fresh.size() > MAX_SINGLE_NOTICES) {
            // The query is ordered by due date, so the first one is the oldest.
            long oldest = ChronoUnit.DAYS.between(fresh.get(0).getDueDate(), today);
            raiseWithMarkers(new NotificationTrigger(
                            companyId, null, TYPE_INVOICE_OVERDUE, PERM_AR_VIEW, "AR_INVOICE", null,
                            Map.of(), summaryKey(TYPE_INVOICE_OVERDUE, null),
                            fresh.size() + " invoices are overdue",
                            fresh.size() + " unpaid customer invoices are past their due date. "
                                    + "The oldest is " + days(oldest) + " overdue."),
                    fresh.stream().map(i -> newMarker(companyId, TYPE_INVOICE_OVERDUE, i.getUid())).toList());
            return;
        }

        Map<Long, String> customers = names.customers(companyId,
                fresh.stream().map(ArInvoice::getCustomerId).distinct().toList());
        for (ArInvoice invoice : fresh) {
            String number = invoice.getDocumentNo() != null ? invoice.getDocumentNo() : invoice.getUid();
            Map<String, String> vals = new HashMap<>();
            // Two catalogues exist: V21 rows use {invoiceNumber}, NotificationTypeSeeder {documentNo}.
            vals.put("invoiceNumber", number);
            vals.put("documentNo", number);
            vals.put("customerName", customers.getOrDefault(invoice.getCustomerId(), "customer"));
            vals.put("outstandingAmount", formatMoney(invoice.getOutstandingAmount(), invoice.getCurrency().value()));
            vals.put("daysOverdue", String.valueOf(ChronoUnit.DAYS.between(invoice.getDueDate(), today)));
            vals.put("sourceUid", invoice.getUid());

            raiseWithMarkers(new NotificationTrigger(
                            companyId, invoice.getBranchId(), TYPE_INVOICE_OVERDUE, PERM_AR_VIEW,
                            "AR_INVOICE", invoice.getUid(), vals,
                            "scan:" + TYPE_INVOICE_OVERDUE + ":" + invoice.getUid()),
                    List.of(newMarker(companyId, TYPE_INVOICE_OVERDUE, invoice.getUid())));
        }
    }

    // -----------------------------------------------------------------------
    // Low-stock scanner (D-7)
    // -----------------------------------------------------------------------

    void scanLowStock(Long companyId) {
        LocalDate today = calendar.today(companyId);
        reArmRecovered(companyId);
        Map<String, NotificationScanMarker> known = markersByKey(companyId, TYPE_LOW_STOCK);

        List<StockOnHand> due = stockOnHand.findAtOrBelowReorderByCompany(companyId).stream()
                .filter(row -> isDue(companyId, known.get(conditionKey(row)), today))
                .toList();
        if (due.isEmpty()) {
            return;
        }
        // A product no longer sold is not re-ordered, so it raises nothing.
        Map<Long, String> products = names.activeProducts(companyId,
                due.stream().map(StockOnHand::getProductId).distinct().toList());
        Map<Long, List<StockOnHand>> byBranch = new LinkedHashMap<>();
        for (StockOnHand row : due) {
            if (products.containsKey(row.getProductId())) {
                byBranch.computeIfAbsent(row.getBranchId(), b -> new ArrayList<>()).add(row);
            }
        }
        if (byBranch.isEmpty()) {
            return;
        }
        Map<Long, String> branches = names.branches(companyId, byBranch.keySet());

        byBranch.forEach((branchId, rows) -> {
            String branchName = branches.getOrDefault(branchId, "your branch");
            if (rows.size() > MAX_SINGLE_NOTICES) {
                raiseWithMarkers(new NotificationTrigger(
                                companyId, branchId, TYPE_LOW_STOCK, PERM_STOCK_VIEW,
                                "STOCK_ON_HAND", null, Map.of(), summaryKey(TYPE_LOW_STOCK, branchId),
                                rows.size() + " items are low on stock",
                                rows.size() + " items at " + branchName
                                        + " are at or below their reorder level."),
                        rows.stream().map(r -> lowStockMarker(companyId, r, known)).toList());
            } else {
                raiseEachLowItem(companyId, today, rows, products, branchName, known);
            }
        });
    }

    private void raiseEachLowItem(Long companyId, LocalDate today, List<StockOnHand> rows,
                                  Map<Long, String> products, String branchName,
                                  Map<String, NotificationScanMarker> known) {
        // STK-10: a row may be low against the product's (or branch's) level, not its own.
        Map<Long, BigDecimal> effectiveLevel = new HashMap<>();
        for (Object[] r : stockOnHand.findEffectiveReorderLevels(companyId,
                rows.stream().map(StockOnHand::getId).toList())) {
            if (r[0] != null && r[1] != null) {
                effectiveLevel.put(((Number) r[0]).longValue(), (BigDecimal) r[1]);
            }
        }
        for (StockOnHand row : rows) {
            BigDecimal level = row.getReorderLevel() != null
                    ? row.getReorderLevel() : effectiveLevel.get(row.getId());
            Map<String, String> vals = new HashMap<>();
            vals.put("productName", products.get(row.getProductId()));
            vals.put("branchName", branchName);
            vals.put("onHandQty", formatQty(row.getQuantity()));
            vals.put("reorderLevel", formatQty(level));
            vals.put("sourceUid", row.getUid());

            // The date tells one day's crossing from the next (isDue allows one per day).
            raiseWithMarkers(new NotificationTrigger(
                            companyId, row.getBranchId(), TYPE_LOW_STOCK, PERM_STOCK_VIEW,
                            "STOCK_ON_HAND", row.getUid(), vals,
                            "scan:" + TYPE_LOW_STOCK + ":" + conditionKey(row) + ":" + today),
                    List.of(lowStockMarker(companyId, row, known)));
        }
    }

    /** Re-arms the markers of rows now above their reorder level (BR-NOTIF-08). */
    private void reArmRecovered(Long companyId) {
        List<NotificationScanMarker> silent = markers
                .findByCompanyIdAndTypeKey(companyId, TYPE_LOW_STOCK).stream()
                .filter(m -> !m.isArmed())
                .toList();
        if (silent.isEmpty()) {
            return;
        }
        Set<String> recovered = new HashSet<>();
        for (StockOnHand row : stockOnHand.findAboveReorderByCompany(companyId)) {
            recovered.add(conditionKey(row));
        }
        List<NotificationScanMarker> toReArm = silent.stream()
                .filter(m -> recovered.contains(m.getConditionKey()))
                .toList();
        if (!toReArm.isEmpty()) {
            tx.executeWithoutResult(s -> {
                Instant now = Instant.now();
                toReArm.forEach(m -> m.reArm(now));
                markers.saveAll(toReArm);
            });
        }
    }

    /**
     * Never notified, or recovered and low again. An item that goes up and down the same day waits
     * until the next one: the trigger key carries the date, so a second notice would be a duplicate.
     */
    private boolean isDue(Long companyId, NotificationScanMarker marker, LocalDate today) {
        return marker == null
                || (marker.isArmed() && !today.equals(calendar.dateOf(companyId, marker.getLastNotifiedAt())));
    }

    // -----------------------------------------------------------------------
    // Near-expiry scanner (ADR-0083): once on entering the window, once on expiry
    // -----------------------------------------------------------------------

    void scanNearExpiry(Long companyId) {
        LocalDate today = calendar.today(companyId);
        Map<String, NotificationScanMarker> known = markersByKey(companyId, TYPE_NEAR_EXPIRY);
        Map<Long, List<NearExpiryQuery.Batch>> near = new LinkedHashMap<>();
        Map<Long, List<NearExpiryQuery.Batch>> expired = new LinkedHashMap<>();
        for (NearExpiryQuery.Batch b : nearExpiry.due(companyId, today)) {
            boolean gone = b.expiryDate().isBefore(today);
            if (!known.containsKey(expiryKey(b, gone))) {
                (gone ? expired : near).computeIfAbsent(b.branchId(), x -> new ArrayList<>()).add(b);
            }
        }
        near.forEach((branchId, rows) -> raiseExpiry(companyId, branchId, rows, false));
        expired.forEach((branchId, rows) -> raiseExpiry(companyId, branchId, rows, true));
    }

    private void raiseExpiry(Long companyId, Long branchId, List<NearExpiryQuery.Batch> rows,
                             boolean gone) {
        if (rows.size() > MAX_SINGLE_NOTICES) {
            String branchName = names.branches(companyId, List.of(branchId))
                    .getOrDefault(branchId, "your branch");
            String what = gone ? "have expired" : "are near expiry";
            raiseWithMarkers(new NotificationTrigger(
                            companyId, branchId, TYPE_NEAR_EXPIRY, PERM_EXPIRY_VIEW, "STOCK_BATCH",
                            null, Map.of(),
                            summaryKey(TYPE_NEAR_EXPIRY + (gone ? ":EXPIRED" : ""), branchId),
                            rows.size() + " batches " + what,
                            rows.size() + " batches in stock at " + branchName + " " + what + "."),
                    rows.stream()
                            .map(b -> newMarker(companyId, TYPE_NEAR_EXPIRY, expiryKey(b, gone)))
                            .toList());
            return;
        }
        for (NearExpiryQuery.Batch b : rows) {
            Map<String, String> vals = new HashMap<>();
            vals.put("productName", b.productName());
            vals.put("lotNumber", b.lotNumber());
            vals.put("expiryDate", b.expiryDate().format(EXPIRY_DATE));
            vals.put("qtyOnHand", formatQty(b.qty()));
            vals.put("sourceUid", b.batchUid());
            // The stored template says "expires on", which reads wrongly once the day has passed.
            raiseWithMarkers(new NotificationTrigger(
                            companyId, branchId, TYPE_NEAR_EXPIRY, PERM_EXPIRY_VIEW, "STOCK_BATCH",
                            b.batchUid(), vals,
                            "scan:" + TYPE_NEAR_EXPIRY + ":" + expiryKey(b, gone),
                            gone ? "Expired: " + b.productName() : null,
                            gone ? "Batch " + b.lotNumber() + " of " + b.productName()
                                    + " expired on " + vals.get("expiryDate") + ". In stock: "
                                    + vals.get("qtyOnHand") + "." : null),
                    List.of(newMarker(companyId, TYPE_NEAR_EXPIRY, expiryKey(b, gone))));
        }
    }

    private static String expiryKey(NearExpiryQuery.Batch b, boolean gone) {
        return b.batchUid() + (gone ? ":EXPIRED" : ":NEAR");
    }

    // -----------------------------------------------------------------------
    // Shift-left-open scanner (ADR-0091): once per shift
    // -----------------------------------------------------------------------

    void scanShiftsLeftOpen(Long companyId) {
        Instant now = Instant.now();
        Map<String, NotificationScanMarker> known = markersByKey(companyId, TYPE_SHIFT_LEFT_OPEN);
        Map<Long, List<ShiftLeftOpenQuery.Shift>> byBranch = new LinkedHashMap<>();
        for (ShiftLeftOpenQuery.Shift s
                : shiftsLeftOpen.openSinceBefore(companyId, now.minus(SHIFT_LEFT_OPEN_AFTER))) {
            if (!known.containsKey(s.uid())) {
                byBranch.computeIfAbsent(s.branchId(), b -> new ArrayList<>()).add(s);
            }
        }
        if (byBranch.isEmpty()) {
            return;
        }
        Map<Long, String> branches = names.branches(companyId, byBranch.keySet());
        byBranch.forEach((branchId, rows) -> {
            String branchName = branches.getOrDefault(branchId, "your branch");
            if (rows.size() > MAX_SINGLE_NOTICES) {
                raiseWithMarkers(new NotificationTrigger(
                                companyId, branchId, TYPE_SHIFT_LEFT_OPEN, PERM_SESSION_RECONCILE,
                                "POS_SESSION", null, Map.of(),
                                summaryKey(TYPE_SHIFT_LEFT_OPEN, branchId),
                                rows.size() + " shifts are still open",
                                rows.size() + " shifts at " + branchName
                                        + " have been open for more than 24 hours. Count the cash and"
                                        + " close them."),
                        rows.stream().map(s -> newMarker(companyId, TYPE_SHIFT_LEFT_OPEN, s.uid())).toList());
                return;
            }
            for (ShiftLeftOpenQuery.Shift s : rows) {
                Map<String, String> vals = new HashMap<>();
                vals.put("sessionNumber", s.sessionNumber() != null ? s.sessionNumber() : "");
                vals.put("tillName", s.tillName() != null ? s.tillName() : "the till");
                vals.put("cashierName", s.cashierName() != null ? s.cashierName() : "the cashier");
                vals.put("branchName", branchName);
                vals.put("openFor", openFor(Duration.between(s.openedAt(), now)));
                vals.put("sourceUid", s.uid());
                raiseWithMarkers(new NotificationTrigger(
                                companyId, branchId, TYPE_SHIFT_LEFT_OPEN, PERM_SESSION_RECONCILE,
                                "POS_SESSION", s.uid(), vals,
                                "scan:" + TYPE_SHIFT_LEFT_OPEN + ":" + s.uid()),
                        List.of(newMarker(companyId, TYPE_SHIFT_LEFT_OPEN, s.uid())));
            }
        });
    }

    /** "26 hours", and from two days on "3 days". */
    static String openFor(Duration open) {
        return open.toHours() < 48 ? open.toHours() + " hours" : open.toDays() + " days";
    }

    // -----------------------------------------------------------------------
    // Shared
    // -----------------------------------------------------------------------

    /**
     * Raises one notice and records its markers in one transaction: both are kept or neither is, so
     * a failure is retried by the next scan. Never throws.
     */
    private void raiseWithMarkers(NotificationTrigger trigger, List<NotificationScanMarker> covered) {
        try {
            tx.executeWithoutResult(s -> {
                raiser.raise(trigger);
                Instant now = Instant.now();
                covered.forEach(m -> m.recordNotified(now));
                markers.saveAll(covered);
            });
        } catch (Exception ex) {
            log.warn("NotificationScanner: could not raise {} for company={} key={}: {}",
                     trigger.typeKey(), trigger.companyId(), trigger.triggerKey(), ex.getMessage());
        }
    }

    private Map<String, NotificationScanMarker> markersByKey(Long companyId, String typeKey) {
        Map<String, NotificationScanMarker> out = new HashMap<>();
        markers.findByCompanyIdAndTypeKey(companyId, typeKey).forEach(m -> out.put(m.getConditionKey(), m));
        return out;
    }

    private static NotificationScanMarker newMarker(Long companyId, String typeKey, String conditionKey) {
        return new NotificationScanMarker(companyId, typeKey, conditionKey);
    }

    private static NotificationScanMarker lowStockMarker(Long companyId, StockOnHand row,
                                                         Map<String, NotificationScanMarker> known) {
        NotificationScanMarker existing = known.get(conditionKey(row));
        return existing != null ? existing : newMarker(companyId, TYPE_LOW_STOCK, conditionKey(row));
    }

    private static String conditionKey(StockOnHand row) {
        return row.getUid() + ":" + row.getBranchId();
    }

    private static String summaryKey(String typeKey, Long branchId) {
        return "scan:" + typeKey + ":summary:" + (branchId != null ? branchId : "all")
                + ":" + Instant.now().toEpochMilli();
    }

    private static String days(long n) {
        return n == 1 ? "1 day" : n + " days";
    }

    private static String formatQty(BigDecimal qty) {
        return qty == null ? "" : new DecimalFormat("#,##0.######").format(qty);
    }

    private static String formatMoney(BigDecimal amount, String currency) {
        if (amount == null) return "0";
        String formatted = new DecimalFormat("#,##0.00").format(amount);
        return (currency != null ? currency + " " : "") + formatted;
    }
}
