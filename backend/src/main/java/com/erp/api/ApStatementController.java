package com.erp.api;

import static com.erp.api.ExportLetterhead.fmtAmt;
import static com.erp.api.ExportLetterhead.fmtAmtOrBlank;
import static com.erp.api.ExportLetterhead.nullToEmpty;

import com.erp.modules.ap.domain.dto.ApAgeingRowDto;
import com.erp.modules.ap.domain.dto.ApBalanceDto;
import com.erp.modules.ap.domain.dto.ApReconciliationDto;
import com.erp.modules.ap.domain.dto.ApSupplierLedgerDto;
import com.erp.modules.ap.domain.dto.ApSupplierLedgerRowDto;
import com.erp.modules.ap.domain.dto.ApSupplierAgeingRowDto;
import com.erp.modules.ap.domain.dto.ApSupplierRefDto;
import com.erp.modules.ap.domain.enums.ApLedgerEntryType;
import com.erp.modules.ap.service.ApAgeingQuery;
import com.erp.modules.ap.service.ApBalanceService;
import com.erp.modules.ap.service.ApReconciliationAsAtQuery;
import com.erp.modules.ap.service.ApSupplierLedgerQuery;
import com.erp.modules.ar.domain.enums.AgeingBucket;
import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.erp.platform.common.time.CompanyCalendar;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AP reporting: balance, ageing, reconciliation, supplier statement (ADR-0015 D-7/D-8).
 * All read-only; permission: AP.VIEW (exports additionally REPORT.EXPORT).
 *
 * <p>The supplier may also be named by {@code supplierUid} — what the web screen sends. It is
 * resolved inside {@code companyId} (a uid from another company is "not found"); the original
 * {@code supplierId} form is unchanged.
 */
@RestController
@RequestMapping("/api/v1/ap/statement")
public class ApStatementController {

    private final ApBalanceService      balanceService;
    private final ApAgeingQuery         ageingQuery;
    private final ApReconciliationAsAtQuery reconciliationQuery;
    private final ApSupplierLedgerQuery ledgerQuery;
    private final TabularExporter       exporter;
    private final ExportLetterhead      letterhead;
    private final CompanyCalendar calendar;

    public ApStatementController(ApBalanceService balanceService,
                                  ApAgeingQuery ageingQuery,
                                  ApReconciliationAsAtQuery reconciliationQuery,
                                  ApSupplierLedgerQuery ledgerQuery,
                                  TabularExporter exporter,
                                  ExportLetterhead letterhead,
                                  CompanyCalendar calendar) {
        this.balanceService      = balanceService;
        this.ageingQuery         = ageingQuery;
        this.reconciliationQuery = reconciliationQuery;
        this.ledgerQuery         = ledgerQuery;
        this.exporter            = exporter;
        this.letterhead          = letterhead;
        this.calendar            = calendar;
    }

    /** Current outstanding balance for a supplier. */
    @GetMapping("/balance")
    @PreAuthorize("@perm.has('AP.VIEW')")
    public ApBalanceDto balance(@RequestParam Long companyId,
                                @RequestParam(required = false) Long supplierId,
                                @RequestParam(required = false) String supplierUid) {
        return balanceService.currentBalance(companyId,
                supplierIdOf(companyId, supplierId, supplierUid));
    }

    /**
     * Ageing breakdown as at a given date (today when omitted). With no supplier named it covers
     * EVERY supplier in the company - the creditors summary (AP-11, mirror of AR's {@code /ageing}).
     */
    @GetMapping("/ageing")
    @PreAuthorize("@perm.has('AP.VIEW')")
    public List<ApAgeingRowDto> ageing(
            @RequestParam Long companyId,
            @RequestParam(required = false) Long supplierId,
            @RequestParam(required = false) String supplierUid,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asAt) {
        boolean named = supplierId != null || (supplierUid != null && !supplierUid.isBlank());
        return ageingQuery.ageing(companyId,
                named ? supplierIdOf(companyId, supplierId, supplierUid) : null,
                asAt != null ? asAt : calendar.today(companyId));
    }

    /**
     * Creditors ageing: one row per supplier (and currency) with an open balance, each with its five
     * buckets and total, net of unapplied debit notes (AP-11 / RPT-03 / LBO-14).
     */
    @GetMapping("/ageing/by-supplier")
    @PreAuthorize("@perm.has('AP.VIEW')")
    public List<ApSupplierAgeingRowDto> ageingBySupplier(
            @RequestParam Long companyId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asAt) {
        return ageingQuery.supplierAgeing(companyId, asAt != null ? asAt : calendar.today(companyId));
    }

    /** The creditors ageing as a document. Same gate as the screen plus {@code REPORT.EXPORT}. */
    @GetMapping("/ageing/by-supplier/export")
    @PreAuthorize("@perm.has('AP.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportAgeingBySupplier(
            @RequestParam Long companyId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asAt,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        LocalDate at = asAt != null ? asAt : calendar.today(companyId);
        // The read runs (and passes its tenant check) BEFORE the letterhead is loaded.
        List<ApSupplierAgeingRowDto> rows = ageingQuery.supplierAgeing(companyId, at);
        ExportLetterhead.Letterhead head = letterhead.forCompany(companyId);
        return ExportLetterhead.download(exporter.export(
                flattenSupplierAgeing(rows, at, head, letterhead.now(companyId)), format));
    }

    /**
     * The supplier's ageing as a document: the five buckets and the total, under the letterhead.
     * Same gate as the screen plus {@code REPORT.EXPORT}.
     */
    @GetMapping("/ageing/export")
    @PreAuthorize("@perm.has('AP.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportAgeing(
            @RequestParam Long companyId,
            @RequestParam(required = false) Long supplierId,
            @RequestParam(required = false) String supplierUid,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asAt,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        LocalDate at = asAt != null ? asAt : calendar.today(companyId);
        ApSupplierRefDto supplier = ledgerQuery.resolveSupplier(companyId, supplierId, supplierUid);
        List<ApAgeingRowDto> rows = ageingQuery.ageing(companyId, supplier.id(), at);
        ExportLetterhead.Letterhead head = letterhead.forCompany(companyId);
        return ExportLetterhead.download(exporter.export(
                flattenAgeing(rows, supplier, at, head, letterhead.now(companyId)), format));
    }

    /**
     * The supplier statement as a document: letterhead, the supplier, the period, balance brought
     * forward, every bill / payment / debit note in the period with a running balance, and the
     * closing balance (what we owe). {@code toDate} defaults to {@code asAt}, then today;
     * {@code fromDate} omitted runs from the supplier's first transaction.
     *
     * <p>The view sibling of this export is the screen's own read ({@code /balance} + the open
     * bills), gated {@code AP.VIEW}; the export requires that AND {@code REPORT.EXPORT}.
     */
    @GetMapping("/export")
    @PreAuthorize("@perm.has('AP.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportStatement(
            @RequestParam Long companyId,
            @RequestParam(required = false) Long supplierId,
            @RequestParam(required = false) String supplierUid,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asAt,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String currency,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        // No currency named: one section per currency the supplier trades in (their own first).
        List<ApSupplierLedgerDto> sections = ledgerQuery.statements(companyId, supplierId,
                supplierUid, fromDate, toDate != null ? toDate : asAt, currency);
        ExportLetterhead.Letterhead head = letterhead.forCompany(companyId);
        return ExportLetterhead.download(exporter.export(
                flattenStatement(sections, head, letterhead.now(companyId)), format));
    }

    /**
     * Sub-ledger vs the AP control account as at {@code asAt} (G-59): the supplier sub-ledger at the
     * end of that day against the journals posted on or before it. {@code asAt} defaults to today in
     * the company's zone.
     */
    @GetMapping("/reconciliation")
    @PreAuthorize("@perm.has('AP.VIEW')")
    public ApReconciliationDto reconcile(
            @RequestParam Long companyId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate asAt) {
        return reconciliationQuery.reconcile(companyId, asAt);
    }

    // -------------------------------------------------------------------------

    /** The id form passes straight through, exactly as before; the uid form is resolved in-company. */
    private Long supplierIdOf(Long companyId, Long supplierId, String supplierUid) {
        if (supplierUid == null || supplierUid.isBlank()) {
            if (supplierId == null) {
                throw new IllegalArgumentException("Choose a supplier.");
            }
            return supplierId;
        }
        return ledgerQuery.resolveSupplier(companyId, null, supplierUid).id();
    }

    static TabularRenderModel flattenStatement(ApSupplierLedgerDto dto,
                                               ExportLetterhead.Letterhead head,
                                               ZonedDateTime now) {
        return flattenStatement(List.of(dto), head, now);
    }

    /** The supplier statement document: one section per currency (one section = the classic layout). */
    static TabularRenderModel flattenStatement(List<ApSupplierLedgerDto> sections,
                                               ExportLetterhead.Letterhead head,
                                               ZonedDateTime now) {
        ApSupplierLedgerDto dto = sections.get(0);
        ReportCompanyHeaderDto company = head != null && head.company() != null
                ? head.company() : dto.company();
        List<String> partyLines = new ArrayList<>();
        partyLines.add("Supplier: " + ArStatementController.party(dto.supplierCode(), dto.supplierName()));
        if (dto.supplierTin() != null && !dto.supplierTin().isBlank()) {
            partyLines.add("Supplier TIN: " + dto.supplierTin());
        }
        if (dto.supplierVrn() != null && !dto.supplierVrn().isBlank()) {
            partyLines.add("Supplier VRN: " + dto.supplierVrn());
        }
        List<ArStatementController.LedgerSection> printable = new ArrayList<>(sections.size());
        for (ApSupplierLedgerDto s : sections) {
            List<List<String>> rows = new ArrayList<>(s.rows().size());
            for (ApSupplierLedgerRowDto r : s.rows()) {
                rows.add(List.of(
                        r.date() != null ? r.date().toString() : "",
                        typeLabel(r.type()),
                        nullToEmpty(r.reference()),
                        nullToEmpty(r.description()),
                        fmtAmtOrBlank(r.debit()),
                        fmtAmtOrBlank(r.credit()),
                        fmtAmt(r.balance())));
            }
            printable.add(new ArStatementController.LedgerSection(s.currency(), s.openingBalance(),
                    rows, s.totalDebit(), s.totalCredit(), s.closingBalance(),
                    s.otherCurrencyCount()));
        }
        return ArStatementController.ledgerDocument("Supplier Statement", company, partyLines,
                dto.fromDate(), dto.toDate(), printable, "Amount owed to supplier",
                "Supplier owes us (advance / credit)", head, now);
    }

    static TabularRenderModel flattenAgeing(List<ApAgeingRowDto> ageing, ApSupplierRefDto supplier,
                                            LocalDate asAt, ExportLetterhead.Letterhead head,
                                            ZonedDateTime now) {
        ReportCompanyHeaderDto company = head != null ? head.company() : null;
        List<String> headerLines = new ArrayList<>(ExportLetterhead.companyLines(company));
        headerLines.add("Supplier: " + ArStatementController.party(supplier.code(), supplier.name()));
        headerLines.add("Ageing as at " + asAt);
        // Rows arrive as one five-bucket block per currency. A single currency prints exactly as
        // before; several get a Currency column and a total per currency (no mixed grand total).
        List<String> currencies = ageing.stream()
                .map(ApAgeingRowDto::currency).distinct().toList();
        boolean multiCurrency = currencies.size() > 1;
        if (!multiCurrency && !currencies.isEmpty() && currencies.get(0) != null) {
            headerLines.add("Currency: " + currencies.get(0));
        }
        if (multiCurrency) {
            headerLines.add("Amounts are in each bill's own currency; totals are per currency.");
        }

        List<Column> columns = multiCurrency
                ? List.of(new Column("Age (days past due)", Align.LEFT),
                        new Column("Currency", Align.LEFT),
                        new Column("Amount", Align.RIGHT))
                : List.of(new Column("Age (days past due)", Align.LEFT),
                        new Column("Amount", Align.RIGHT));
        List<List<String>> rows = new ArrayList<>(ageing.size() + currencies.size());
        Map<String, BigDecimal> totals = new LinkedHashMap<>();
        for (ApAgeingRowDto r : ageing) {
            BigDecimal v = r.amount() != null ? r.amount() : BigDecimal.ZERO;
            totals.merge(nullToEmpty(r.currency()), v, BigDecimal::add);
            rows.add(multiCurrency
                    ? List.of(bucketLabel(r.bucket()), nullToEmpty(r.currency()), fmtAmt(v))
                    : List.of(bucketLabel(r.bucket()), fmtAmt(v)));
        }
        List<String> totalsRow;
        if (!multiCurrency) {
            BigDecimal total = totals.isEmpty() ? BigDecimal.ZERO : totals.values().iterator().next();
            totalsRow = List.of("TOTAL OUTSTANDING", fmtAmt(total));
        } else {
            totalsRow = null;
            totals.forEach((ccy, t) -> rows.add(List.of("TOTAL OUTSTANDING " + ccy, ccy, fmtAmt(t))));
        }

        List<String> footer = new ArrayList<>();
        footer.add("Open bills net of unapplied debit notes; payments not yet allocated to a bill"
                + " are not in these buckets.");
        footer.add(ExportLetterhead.printFootprint(company, now));

        return new TabularRenderModel("Supplier Ageing", headerLines,
                ExportLetterhead.generatedAt(now), columns, rows, totalsRow, footer,
                head != null ? head.logoDataUri() : null);
    }

    /** The creditors ageing document: one row per supplier (and currency), totals per currency. */
    static TabularRenderModel flattenSupplierAgeing(List<ApSupplierAgeingRowDto> ageing,
                                                    LocalDate asAt,
                                                    ExportLetterhead.Letterhead head,
                                                    ZonedDateTime now) {
        ReportCompanyHeaderDto company = head != null ? head.company() : null;
        List<String> headerLines = new ArrayList<>(ExportLetterhead.companyLines(company));
        headerLines.add("Ageing as at " + asAt);
        List<String> currencies = ageing.stream()
                .map(ApSupplierAgeingRowDto::currency).distinct().toList();
        boolean multiCurrency = currencies.size() > 1;
        if (!multiCurrency && !currencies.isEmpty() && currencies.get(0) != null) {
            headerLines.add("Currency: " + currencies.get(0));
        }
        if (multiCurrency) {
            headerLines.add("Amounts are in each bill's own currency; totals are per currency.");
        }

        List<Column> columns = new ArrayList<>(List.of(
                new Column("Code", Align.LEFT),
                new Column("Supplier", Align.LEFT)));
        if (multiCurrency) {
            columns.add(new Column("Currency", Align.LEFT));
        }
        columns.addAll(List.of(
                new Column("Current", Align.RIGHT),
                new Column("1-30 days", Align.RIGHT),
                new Column("31-60 days", Align.RIGHT),
                new Column("61-90 days", Align.RIGHT),
                new Column("Over 90 days", Align.RIGHT),
                new Column("Total", Align.RIGHT)));

        Map<String, BigDecimal[]> sums = new LinkedHashMap<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<List<String>> rows = new ArrayList<>(ageing.size() + currencies.size());
        for (ApSupplierAgeingRowDto r : ageing) {
            BigDecimal[] cells = {r.current(), r.days1to30(), r.days31to60(),
                    r.days61to90(), r.days91Plus(), r.total()};
            String ccy = nullToEmpty(r.currency());
            BigDecimal[] acc = sums.computeIfAbsent(ccy, c -> zeros());
            counts.merge(ccy, 1, Integer::sum);
            List<String> row = new ArrayList<>(columns.size());
            row.add(nullToEmpty(r.supplierCode()));
            row.add(nullToEmpty(r.supplierName()));
            if (multiCurrency) {
                row.add(ccy);
            }
            for (int i = 0; i < cells.length; i++) {
                BigDecimal v = cells[i] != null ? cells[i] : BigDecimal.ZERO;
                acc[i] = acc[i].add(v);
                row.add(fmtAmt(v));
            }
            rows.add(row);
        }

        List<String> totalsRow = null;
        if (!multiCurrency) {
            BigDecimal[] acc = sums.isEmpty() ? zeros() : sums.values().iterator().next();
            totalsRow = new ArrayList<>(8);
            totalsRow.add("");
            totalsRow.add("TOTAL (" + ageing.size() + " supplier" + (ageing.size() == 1 ? ")" : "s)"));
            for (BigDecimal v : acc) {
                totalsRow.add(fmtAmt(v));
            }
        } else {
            for (Map.Entry<String, BigDecimal[]> e : sums.entrySet()) {
                int n = counts.getOrDefault(e.getKey(), 0);
                List<String> line = new ArrayList<>(columns.size());
                line.add("");
                line.add("TOTAL " + e.getKey() + " (" + n + " supplier" + (n == 1 ? ")" : "s)"));
                line.add(e.getKey());
                for (BigDecimal v : e.getValue()) {
                    line.add(fmtAmt(v));
                }
                rows.add(line);
            }
        }

        List<String> footer = new ArrayList<>();
        if (ageing.isEmpty()) {
            footer.add("No supplier has an open balance.");
        }
        footer.add("Buckets count days past each bill's due date; unapplied debit notes are netted"
                + " by their note date. Payments not yet allocated to a bill are not in these buckets.");
        footer.add(ExportLetterhead.printFootprint(company, now));

        return new TabularRenderModel("Creditors Ageing by Supplier", headerLines,
                ExportLetterhead.generatedAt(now), columns, rows, totalsRow, footer,
                head != null ? head.logoDataUri() : null);
    }

    private static BigDecimal[] zeros() {
        return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
    }

    static String bucketLabel(AgeingBucket bucket) {
        if (bucket == null) {
            return "";
        }
        return switch (bucket) {
            case CURRENT  -> "Current (not yet due)";
            case D1_30    -> "1-30 days";
            case D31_60   -> "31-60 days";
            case D61_90   -> "61-90 days";
            case D90_PLUS -> "Over 90 days";
        };
    }

    private static String typeLabel(ApLedgerEntryType type) {
        if (type == null) {
            return "";
        }
        return switch (type) {
            case OPENING_BALANCE  -> "Opening balance";
            case BILL             -> "Bill";
            case PAYMENT          -> "Payment";
            case PAYMENT_REVERSAL -> "Reversal";
            case DEBIT_NOTE       -> "Debit note";
        };
    }
}
