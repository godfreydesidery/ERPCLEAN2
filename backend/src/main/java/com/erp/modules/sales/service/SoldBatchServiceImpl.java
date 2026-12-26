package com.erp.modules.sales.service;

import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.sales.domain.dto.BatchChoicesDto;
import com.erp.modules.sales.domain.dto.DeliveryLineDto;
import com.erp.modules.sales.domain.dto.LineBatchRequest;
import com.erp.modules.sales.domain.dto.SaleLineBatchDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceLineDto;
import com.erp.modules.sales.domain.entity.DeliveryLine;
import com.erp.modules.sales.domain.entity.SaleLineBatch;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesInvoiceLine;
import com.erp.modules.sales.domain.entity.SalesSettings;
import com.erp.modules.sales.domain.enums.DocumentOrigin;
import com.erp.modules.sales.domain.enums.ExpiredStockAction;
import com.erp.modules.sales.domain.exception.ExpiredStockException;
import com.erp.modules.sales.repository.SaleLineBatchRepository;
import com.erp.modules.sales.repository.SalesSettingsRepository;
import com.erp.modules.stock.domain.dto.BatchShare;
import com.erp.modules.stock.domain.dto.ProductBatches;
import com.erp.modules.stock.service.BatchStockService;
import com.erp.modules.stock.service.StockLocationService;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link SoldBatchService}. Sales owns {@code sale_line_batches} and decides here, in the sale's own
 * transaction; the stock posting that follows through the outbox takes the same batches.
 */
@Service
@Transactional
public class SoldBatchServiceImpl implements SoldBatchService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final SaleLineBatchRepository sold;
    private final BatchStockService stock;
    private final StockLocationService locations;
    private final SalesSettingsRepository settings;
    private final ProductRepository products;
    private final ExpiredStockGuard expiredGuard;
    private final ScopeGuard scopeGuard;
    private final CompanyCalendar calendar;
    private final AuditService audit;

    public SoldBatchServiceImpl(SaleLineBatchRepository sold, BatchStockService stock,
                                StockLocationService locations, SalesSettingsRepository settings,
                                ProductRepository products, ExpiredStockGuard expiredGuard,
                                ScopeGuard scopeGuard, CompanyCalendar calendar,
                                AuditService audit) {
        this.sold = sold;
        this.stock = stock;
        this.locations = locations;
        this.settings = settings;
        this.products = products;
        this.expiredGuard = expiredGuard;
        this.scopeGuard = scopeGuard;
        this.calendar = calendar;
        this.audit = audit;
    }

    /** One line to plan. {@code picked} empty means automatic. */
    private record Need(Long productId, String productName, BigDecimal qty,
                        Map<String, BigDecimal> picked, Long authorisedBy) {
    }

    // -------------------------------------------------------------------------
    // Draft
    // -------------------------------------------------------------------------

    @Override
    public void setOnDraftLine(SalesInvoice invoice, SalesInvoiceLine line,
                               List<LineBatchRequest> picked, String expiredAuthorisedByUid) {
        Map<String, BigDecimal> lots = pickedLots(line.getCompanyId(), line.getProductName(),
                line.getQtyInBase(), picked);
        if (!lots.isEmpty() && invoice.getOrigin() == DocumentOrigin.SALES_ORDER) {
            throw new ConflictException("The batches of an invoice raised from a delivery are on the "
                    + "delivery.");
        }
        clearDraftLines(line.getCompanyId(), List.of(line));
        Long manager = expiredGuard.authoriserId(line.getCompanyId(), expiredAuthorisedByUid);
        if (lots.isEmpty() && manager == null) {
            return;   // automatic: planned when the sale is finalised
        }
        LocalDate today = calendar.today(line.getCompanyId());
        List<BatchShare> plan = plan(line.getCompanyId(), line.getBranchId(), List.of(new Need(
                line.getProductId(), line.getProductName(), line.getQtyInBase(), lots, manager)),
                today, true).get(0);
        saveInvoiceLine(line, plan, !lots.isEmpty(), manager);
    }

    @Override
    public void clearDraftLines(Long companyId, Collection<SalesInvoiceLine> lines) {
        if (!lines.isEmpty()) {
            sold.deleteDraftBatches(companyId, lines.stream().map(SalesInvoiceLine::getId).toList());
        }
    }

    // -------------------------------------------------------------------------
    // Sale and delivery
    // -------------------------------------------------------------------------

    @Override
    public void finaliseLines(SalesInvoice invoice, List<SalesInvoiceLine> lines, LocalDate soldOn) {
        Map<Long, List<SaleLineBatch>> before = sold
                .findByCompanyIdAndSalesInvoiceLineIdInOrderByIdAsc(invoice.getCompanyId(),
                        lines.stream().map(SalesInvoiceLine::getId).toList()).stream()
                .collect(Collectors.groupingBy(SaleLineBatch::getSalesInvoiceLineId));
        List<Need> needs = lines.stream().map(l -> {
            List<SaleLineBatch> rows = before.getOrDefault(l.getId(), List.of());
            Map<String, BigDecimal> lots = new LinkedHashMap<>();
            rows.stream().filter(r -> r.isChosenByUser() && !invoice.isSoldOffline())
                    .forEach(r -> lots.merge(r.getLotNumber(), r.getQtyInBase(), BigDecimal::add));
            Long manager = rows.stream().map(SaleLineBatch::getExpiredAuthorisedBy)
                    .filter(Objects::nonNull).findFirst().orElse(null);
            return new Need(l.getProductId(), l.getProductName(), l.getQtyInBase(), lots, manager);
        }).toList();

        // An offline sale already happened (ADR-0068): it is recorded, never refused.
        List<List<BatchShare>> plans = plan(invoice.getCompanyId(), invoice.getBranchId(), needs,
                soldOn, !invoice.isSoldOffline());
        if (!before.isEmpty()) {
            clearDraftLines(invoice.getCompanyId(), lines);
        }
        for (int i = 0; i < lines.size(); i++) {
            Need n = needs.get(i);
            saveInvoiceLine(lines.get(i), plans.get(i), !n.picked().isEmpty(), n.authorisedBy());
            auditExpired(plans.get(i), n, "sales_invoices", invoice.getId(), invoice.getUid());
        }
    }

    @Override
    public void sellOnDelivery(List<DeliveryLine> lines, List<Pick> picks) {
        if (lines.isEmpty()) {
            return;
        }
        Long companyId = lines.get(0).getCompanyId();
        List<Need> needs = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            DeliveryLine l = lines.get(i);
            needs.add(new Need(l.getProductId(), l.getProductName(), l.getQtyDeliveredBase(),
                    pickedLots(companyId, l.getProductName(), l.getQtyDeliveredBase(),
                            picks.get(i).batches()),
                    expiredGuard.authoriserId(companyId, picks.get(i).expiredAuthorisedByUid())));
        }
        // Today, not the date on the document: the goods leave the shelf now.
        List<List<BatchShare>> plans = plan(companyId, lines.get(0).getBranchId(), needs,
                calendar.today(companyId), true);
        for (int i = 0; i < lines.size(); i++) {
            DeliveryLine l = lines.get(i);
            Need n = needs.get(i);
            for (BatchShare s : plans.get(i)) {
                sold.save(SaleLineBatch.onDeliveryLine(l, s.lotNumber(), s.expiryDate(), s.qty(),
                        !n.picked().isEmpty(), s.expired() ? n.authorisedBy() : null, actorId()));
            }
            auditExpired(plans.get(i), n, "delivery_lines", l.getId(), l.getUid());
        }
    }

    /**
     * The batches of each line, in line order; stock with no batch is left out. Lines of one product
     * share what is there, and so do sales whose stock posting is still on its way.
     */
    private List<List<BatchShare>> plan(Long companyId, Long branchId, List<Need> needs,
                                        LocalDate today, boolean enforce) {
        Set<Long> ids = needs.stream().map(Need::productId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Long, ProductBatches> free = new HashMap<>(
                stock.batchesOf(companyId, branchId, null, ids));
        if (!free.isEmpty()) {
            for (SaleLineBatchRepository.Pending p : sold.findPending(companyId, branchId,
                    free.keySet())) {
                free.computeIfPresent(p.getProductId(),
                        (id, b) -> without(b, p.getLotNumber(), p.getQty()));
            }
        }
        List<List<BatchShare>> out = new ArrayList<>();
        for (Need n : needs) {
            ProductBatches here = free.get(n.productId());
            if (here == null) {
                if (!n.picked().isEmpty()) {
                    throw tooLittle(n.picked().keySet().iterator().next(), BigDecimal.ZERO,
                            n.productName());
                }
                out.add(List.of());
                continue;
            }
            List<BatchShare> shares = n.picked().isEmpty() ? stock.plan(here, n.qty(), today)
                    : take(here, n, today);
            for (BatchShare s : shares) {
                here = without(here, s.lotNumber(), s.qty());
                if (enforce && s.expired()) {
                    refuseExpired(companyId, n, s);
                }
            }
            free.put(n.productId(), here);
            out.add(shares.stream().filter(s -> s.lotNumber() != null).toList());
        }
        return out;
    }

    private static List<BatchShare> take(ProductBatches here, Need n, LocalDate today) {
        List<BatchShare> out = new ArrayList<>();
        n.picked().forEach((number, qty) -> {
            ProductBatches.Lot lot = here.lots().stream()
                    .filter(l -> l.lotNumber().equals(number)).findFirst().orElse(null);
            if (lot == null || lot.qty().compareTo(qty) < 0) {
                throw tooLittle(number, lot == null ? BigDecimal.ZERO : lot.qty(), n.productName());
            }
            out.add(new BatchShare(number, lot.expiryDate(), qty,
                    lot.expiryDate() != null && lot.expiryDate().isBefore(today)));
        });
        return out;
    }

    private static ProductBatches without(ProductBatches b, String lotNumber, BigDecimal qty) {
        if (lotNumber == null) {
            return new ProductBatches(b.lots(), b.unbatched().subtract(qty));
        }
        return new ProductBatches(b.lots().stream().map(l -> l.lotNumber().equals(lotNumber)
                        ? new ProductBatches.Lot(l.uid(), l.lotNumber(), l.expiryDate(),
                                l.qty().subtract(qty).max(BigDecimal.ZERO)) : l).toList(),
                b.unbatched());
    }

    private void refuseExpired(Long companyId, Need n, BatchShare s) {
        boolean blocked = settingsOf(companyId).getExpiredStockAction() == ExpiredStockAction.BLOCK;
        if (!blocked && n.authorisedBy() != null) {
            return;
        }
        throw new ExpiredStockException("Batch " + s.lotNumber() + " of " + n.productName()
                + " has expired (" + s.expiryDate().format(DAY) + "). " + (blocked ? "It cannot be sold."
                        : "A manager must approve the sale."),
                blocked ? ExpiredStockException.BLOCKED : ExpiredStockException.APPROVAL_REQUIRED);
    }

    private static ConflictException tooLittle(String lot, BigDecimal qty, String product) {
        return new ConflictException("Batch " + lot + " of " + product + " has only "
                + plain(qty) + " in stock here.");
    }

    /** Checks what the user picked against the setting and the line's quantity. */
    private Map<String, BigDecimal> pickedLots(Long companyId, String productName,
                                               BigDecimal qtyInBase, List<LineBatchRequest> picked) {
        Map<String, BigDecimal> lots = new LinkedHashMap<>();
        if (picked == null || picked.isEmpty()) {
            return lots;
        }
        if (!settingsOf(companyId).isAllowBatchChoice()) {
            throw new ConflictException("Choosing the batch is switched off in Sales Settings.");
        }
        BigDecimal total = BigDecimal.ZERO;
        for (LineBatchRequest p : picked) {
            if (p.lotNumber() == null || p.lotNumber().isBlank() || p.quantity() == null
                    || p.quantity().signum() <= 0) {
                throw new IllegalArgumentException("Each batch needs a number and a quantity.");
            }
            lots.merge(p.lotNumber().trim(), p.quantity(), BigDecimal::add);
            total = total.add(p.quantity());
        }
        if (total.compareTo(qtyInBase) != 0) {
            throw new IllegalArgumentException("The batches of " + productName + " add up to "
                    + plain(total) + ", but " + plain(qtyInBase) + " is being sold.");
        }
        return lots;
    }

    private void saveInvoiceLine(SalesInvoiceLine line, List<BatchShare> plan, boolean chosen,
                                 Long manager) {
        for (BatchShare s : plan) {
            sold.save(SaleLineBatch.onInvoiceLine(line, s.lotNumber(), s.expiryDate(), s.qty(),
                    chosen, manager, actorId()));
        }
    }

    private void auditExpired(List<BatchShare> plan, Need n, String target, Long id, String uid) {
        for (BatchShare s : plan) {
            if (s.expired() && n.authorisedBy() != null) {
                audit.record(AuditEvent.of(AuditActions.SALES_EXPIRED_OVERRIDE, target, id, uid)
                        .detail(Map.of("product", n.productName(), "lotNumber", s.lotNumber(),
                                "expiryDate", String.valueOf(s.expiryDate()),
                                "quantity", plain(s.qty()),
                                "authorisedBy", String.valueOf(n.authorisedBy()))));
            }
        }
    }

    // -------------------------------------------------------------------------
    // Reads
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<SalesInvoiceLineDto> describe(Long companyId, List<SalesInvoiceLineDto> lines) {
        if (lines.isEmpty()) {
            return lines;
        }
        Map<Long, List<SaleLineBatchDto>> byLine = sold
                .findByCompanyIdAndSalesInvoiceLineIdInOrderByIdAsc(companyId,
                        lines.stream().map(SalesInvoiceLineDto::id).toList()).stream()
                .collect(Collectors.groupingBy(SaleLineBatch::getSalesInvoiceLineId,
                        Collectors.mapping(b -> toDto(companyId, b), Collectors.toList())));
        return byLine.isEmpty() ? lines : lines.stream()
                .map(l -> byLine.containsKey(l.id()) ? l.withBatches(byLine.get(l.id())) : l).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeliveryLineDto> describeDelivery(Long companyId, List<DeliveryLineDto> lines) {
        if (lines.isEmpty()) {
            return lines;
        }
        Map<Long, List<SaleLineBatchDto>> byLine = sold
                .findByCompanyIdAndDeliveryLineIdInOrderByIdAsc(companyId,
                        lines.stream().map(DeliveryLineDto::id).toList()).stream()
                .collect(Collectors.groupingBy(SaleLineBatch::getDeliveryLineId,
                        Collectors.mapping(b -> toDto(companyId, b), Collectors.toList())));
        return byLine.isEmpty() ? lines : lines.stream()
                .map(l -> byLine.containsKey(l.id()) ? l.withBatches(byLine.get(l.id())) : l).toList();
    }

    private SaleLineBatchDto toDto(Long companyId, SaleLineBatch b) {
        return new SaleLineBatchDto(b.getLotNumber(), b.getExpiryDate(), b.getQtyInBase(),
                b.getExpiryDate() != null && b.getExpiryDate().isBefore(
                        calendar.dateOf(companyId, b.getCreatedAt())));
    }

    @Override
    @Transactional(readOnly = true)
    public BatchChoicesDto choices(String productUid, String locationUid) {
        RequestContext.Principal who = RequestContext.get();
        Product product = products.findByUid(productUid)
                .orElseThrow(() -> new NotFoundException("Product not found."));
        scopeGuard.assertCanActIn(who, product.getCompanyId());
        Long companyId = product.getCompanyId();
        Long locationId = locationUid == null || locationUid.isBlank() ? null
                : locations.getByUid(locationUid).id();
        SalesSettings s = settingsOf(companyId);
        LocalDate today = calendar.dateOf(companyId, Instant.now());
        int days = product.getNearExpiryDays() != null ? product.getNearExpiryDays()
                : s.getNearExpiryDays();
        ProductBatches here = stock.batchesOf(companyId, who.branchId(), locationId,
                List.of(product.getId())).get(product.getId());
        List<BatchChoicesDto.Choice> choices = here == null ? new ArrayList<>()
                : here.lots().stream().map(l -> {
                    boolean expired = l.expiryDate() != null && l.expiryDate().isBefore(today);
                    return new BatchChoicesDto.Choice(l.uid(), l.lotNumber(), l.expiryDate(), l.qty(),
                            expired, !expired && l.expiryDate() != null
                                    && !l.expiryDate().isAfter(today.plusDays(days)));
                }).collect(Collectors.toCollection(ArrayList::new));
        // The order they would be used: expired ones last (ADR-0083 D-2).
        choices.sort(java.util.Comparator.comparing(BatchChoicesDto.Choice::expired));
        // A product that never had a batch: all its stock has none.
        BigDecimal unbatched = here != null ? here.unbatched()
                : stock.onHandAt(companyId, who.branchId(), locationId, product.getId());
        return new BatchChoicesDto(s.isAllowBatchChoice(), s.getExpiredStockAction(), days, choices,
                unbatched.max(BigDecimal.ZERO));
    }

    private SalesSettings settingsOf(Long companyId) {
        return settings.findByCompanyId(companyId)
                .orElseGet(() -> new SalesSettings(companyId, null));
    }

    private static String plain(BigDecimal q) {
        return q.stripTrailingZeros().toPlainString();
    }

    private static Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.userId() : null;
    }
}
