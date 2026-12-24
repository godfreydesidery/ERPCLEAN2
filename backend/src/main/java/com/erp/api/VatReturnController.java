package com.erp.api;

import static com.erp.api.ExportLetterhead.fmtAmt;
import static com.erp.api.ExportLetterhead.nullToEmpty;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.erp.modules.tax.domain.dto.FileVatReturnRequest;
import com.erp.modules.tax.domain.dto.OpenVatReturnRequest;
import com.erp.modules.tax.domain.dto.RecordTaxPaymentRequest;
import com.erp.modules.tax.domain.dto.VatGlTieOutDto;
import com.erp.modules.tax.domain.dto.VatPriorPeriodDto;
import com.erp.modules.tax.domain.dto.VatReturnBandDto;
import com.erp.modules.tax.domain.dto.VatReturnDto;
import com.erp.modules.tax.domain.dto.VatScheduleDto;
import com.erp.modules.tax.domain.enums.VatReturnStatus;
import com.erp.modules.tax.service.VatGlTieOutQuery;
import com.erp.modules.tax.service.VatPriorPeriodQuery;
import com.erp.modules.tax.service.VatReturnScheduleQuery;
import com.erp.modules.tax.service.VatReturnService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * VAT return lifecycle endpoints (ADR-0017 D-4, FR-VAT-01/02/08).
 * Permissions seeded in V14: VAT.RETURN.PREPARE, VAT.RETURN.FILE, VAT.VIEW.
 */
@RestController
@RequestMapping("/api/v1/vat/returns")
public class VatReturnController {

    private final VatReturnService       service;
    private final VatReturnScheduleQuery schedules;
    private final TabularExporter        exporter;
    private final ExportLetterhead       letterhead;
    private final VatPriorPeriodQuery    priorPeriod;
    private final VatGlTieOutQuery       tieOut;

    public VatReturnController(VatReturnService service, VatReturnScheduleQuery schedules,
                               TabularExporter exporter, ExportLetterhead letterhead,
                               VatPriorPeriodQuery priorPeriod, VatGlTieOutQuery tieOut) {
        this.service     = service;
        this.schedules   = schedules;
        this.exporter    = exporter;
        this.letterhead  = letterhead;
        this.priorPeriod = priorPeriod;
        this.tieOut      = tieOut;
    }

    /** Open a new DRAFT VAT return for the given company-month (FR-VAT-01). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#req.companyUid,'company','VAT.RETURN.PREPARE')")
    public VatReturnDto open(@Valid @RequestBody OpenVatReturnRequest req) {
        return service.open(req);
    }

    /** Recompute a DRAFT return (FR-VAT-02). */
    @PostMapping("/uid/{uid}/recompute")
    @PreAuthorize("@perm.scoped(#uid,'vatreturn','VAT.RETURN.PREPARE')")
    public VatReturnDto recompute(@PathVariable String uid) {
        return service.recompute(uid);
    }

    /** File (lock) a DRAFT return — freeze + GL settlement (FR-VAT-08). */
    @PostMapping("/uid/{uid}/file")
    @PreAuthorize("@perm.scoped(#uid,'vatreturn','VAT.RETURN.FILE')")
    public VatReturnDto file(@PathVariable String uid,
                              @Valid @RequestBody FileVatReturnRequest req) {
        return service.file(uid, req);
    }

    /**
     * ACC-07: record paying a FILED return's net VAT to TRA from a cash/bank account
     * (DR VAT Due / CR the account). Same gate as filing — the act that created the liability.
     */
    @PostMapping("/uid/{uid}/payments")
    @PreAuthorize("@perm.scoped(#uid,'vatreturn','VAT.RETURN.FILE')")
    public VatReturnDto recordPayment(@PathVariable String uid,
                                      @Valid @RequestBody RecordTaxPaymentRequest req) {
        return service.recordPayment(uid, req);
    }

    /** Single return by uid. */
    @GetMapping("/uid/{uid}")
    @PreAuthorize("@perm.scoped(#uid,'vatreturn','VAT.VIEW')")
    public VatReturnDto getByUid(@PathVariable String uid) {
        return service.getByUid(uid);
    }

    /**
     * G-20 / F-17: the prior-period documents this return carries — dated in a month whose return
     * was already filed when they were entered — at their original dates. Same gate as the return.
     */
    @GetMapping("/uid/{uid}/prior-period-documents")
    @PreAuthorize("@perm.scoped(#uid,'vatreturn','VAT.VIEW')")
    public VatPriorPeriodDto priorPeriodDocuments(@PathVariable String uid) {
        return priorPeriod.forReturn(uid);
    }

    /**
     * G-20 / INT-G18: the return tied out to the VAT control accounts — output VAT vs the VAT
     * Payable movement, input VAT vs the VAT Input movement, the difference and what explains it.
     * Read-only; same gate as the return.
     */
    @GetMapping("/uid/{uid}/gl-tie-out")
    @PreAuthorize("@perm.scoped(#uid,'vatreturn','VAT.VIEW')")
    public VatGlTieOutDto glTieOut(@PathVariable String uid) {
        return tieOut.forReturn(uid);
    }

    /**
     * The return face as a document — the rate bands and the summary boxes exactly as the detail
     * screen shows them, under the company letterhead with its TIN and VRN. Same gate as the screen
     * plus {@code REPORT.EXPORT}. A DRAFT prints marked as such, so it cannot pass for a filed return.
     */
    @GetMapping("/uid/{uid}/export")
    @PreAuthorize("@perm.scoped(#uid,'vatreturn','VAT.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> export(@PathVariable String uid,
                                         @RequestParam(defaultValue = "PDF") ExportFormat format) {
        VatReturnDto dto = service.getByUid(uid);
        ExportLetterhead.Letterhead head = letterhead.forCompany(dto.companyId());
        return ExportLetterhead.download(exporter.export(
                flatten(dto, priorPeriod.forReturn(uid), head, letterhead.now(dto.companyId())),
                format));
    }

    /**
     * RPT-14 / PAR-06: the per-invoice SALES schedule behind the return's output VAT (invoices,
     * voids and credit notes of the period; customer TIN/VRN; EFD number). Same gate as the return
     * export. XLSX by default; CSV for an upload; PDF to print.
     */
    @GetMapping("/uid/{uid}/schedules/sales/export")
    @PreAuthorize("@perm.scoped(#uid,'vatreturn','VAT.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportSalesSchedule(
            @PathVariable String uid, @RequestParam(defaultValue = "XLSX") ExportFormat format) {
        VatScheduleDto dto = schedules.sales(uid);
        return ExportLetterhead.download(exporter.export(flattenSchedule(dto, true,
                letterhead.forCompany(dto.companyId()), ZonedDateTime.now()), format));
    }

    /**
     * RPT-14 / PAR-06: the per-bill PURCHASES schedule behind the return's input VAT (bills and debit
     * notes of the period; supplier TIN/VRN and tax invoice number). Same gate as the return export.
     */
    @GetMapping("/uid/{uid}/schedules/purchases/export")
    @PreAuthorize("@perm.scoped(#uid,'vatreturn','VAT.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportPurchasesSchedule(
            @PathVariable String uid, @RequestParam(defaultValue = "XLSX") ExportFormat format) {
        VatScheduleDto dto = schedules.purchases(uid);
        return ExportLetterhead.download(exporter.export(flattenSchedule(dto, false,
                letterhead.forCompany(dto.companyId()), ZonedDateTime.now()), format));
    }

    /** Paged list by company. */
    @GetMapping
    @PreAuthorize("@perm.has('VAT.VIEW')")
    public ApiResponse<List<VatReturnDto>> list(@RequestParam Long companyId, Pageable pageable) {
        Page<VatReturnDto> page = service.listByCompany(companyId, pageable);
        return ApiResponse.ok(page.getContent(), PageMeta.from(page));
    }

    // -------------------------------------------------------------------------

    static TabularRenderModel flatten(VatReturnDto r, ExportLetterhead.Letterhead head,
                                      ZonedDateTime now) {
        return flatten(r, null, head, now);
    }

    /**
     * The return face; with {@code prior} (G-20), the output and input lines split into the period's
     * own figure and the prior-period documents carried, which are then listed at their original
     * dates.
     */
    static TabularRenderModel flatten(VatReturnDto r, VatPriorPeriodDto prior,
                                      ExportLetterhead.Letterhead head, ZonedDateTime now) {
        List<VatPriorPeriodDto.Line> priorLines = prior != null && prior.lines() != null
                ? prior.lines() : List.of();
        BigDecimal priorOut = prior != null ? orZero(prior.outputVat()) : BigDecimal.ZERO;
        BigDecimal priorIn  = prior != null ? orZero(prior.inputVat()) : BigDecimal.ZERO;
        boolean hasPriorOut = priorLines.stream().anyMatch(l -> "OUTPUT".equals(l.side()));
        boolean hasPriorIn  = priorLines.stream().anyMatch(l -> "INPUT".equals(l.side()));
        ReportCompanyHeaderDto company = head != null ? head.company() : null;
        List<String> headerLines = new ArrayList<>(ExportLetterhead.companyLines(company));
        headerLines.add("Return No: " + nullToEmpty(r.returnNumber())
                + (r.amendment() ? "  (amended return)" : ""));
        headerLines.add("Period: " + r.periodStart() + " to " + r.periodEnd()
                + "    Due: " + (r.dueDate() != null ? r.dueDate().toString() : ""));
        if (r.status() == VatReturnStatus.FILED) {
            headerLines.add("Status: FILED on "
                    + (r.filingDate() != null ? r.filingDate().toString() : "")
                    + "    TRA reference: " + nullToEmpty(r.filingReference()));
        } else {
            headerLines.add("Status: DRAFT — not yet filed; figures may still change");
        }

        List<Column> columns = List.of(
                new Column("Item", Align.LEFT),
                new Column("Taxable Value", Align.RIGHT),
                new Column("VAT", Align.RIGHT));

        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("Supplies by tax band", "", ""));
        List<VatReturnBandDto> bands = r.bands() != null ? r.bands() : List.of();
        if (bands.isEmpty()) {
            rows.add(List.of("  No supplies in this period", "", ""));
        }
        for (VatReturnBandDto b : bands) {
            rows.add(List.of("  " + bandLabel(b.taxBand()), fmtAmt(b.taxableBase()),
                    fmtAmt(b.outputVat())));
        }
        if (hasPriorOut) {
            rows.add(List.of("Total sales turnover / output VAT of the period",
                    fmtAmt(r.salesTurnover()), fmtAmt(orZero(r.outputVat()).subtract(priorOut))));
            rows.add(List.of("Add / (less): output VAT on prior-period documents", "",
                    fmtAmt(priorOut)));
            rows.add(List.of("Total output VAT", "", fmtAmt(r.outputVat())));
        } else {
            rows.add(List.of("Total sales turnover / output VAT", fmtAmt(r.salesTurnover()),
                    fmtAmt(r.outputVat())));
        }
        rows.add(List.of("  of which zero-rated sales", fmtAmt(r.zeroRatedSales()), ""));
        rows.add(List.of("  of which exempt sales", fmtAmt(r.exemptSales()), ""));
        // Purchases turnover is not computed on every return; blank, never 0.00, when it is not.
        rows.add(List.of("Purchases turnover", fmtAmt(r.purchasesTurnover()), ""));
        if (hasPriorIn) {
            rows.add(List.of("Less: input VAT of the period", "",
                    bracketed(orZero(r.inputVat()).subtract(priorIn))));
            rows.add(List.of("Less: input VAT on prior-period documents", "", bracketed(priorIn)));
            rows.add(List.of("Less: total input VAT (deductible)", "", bracketed(r.inputVat())));
        } else {
            rows.add(List.of("Less: input VAT (deductible)", "", bracketed(r.inputVat())));
        }
        rows.add(List.of("Add / (less): adjustments", "", fmtAmt(r.adjustmentsTotal())));
        rows.add(List.of("Less: credit brought forward", "", bracketed(r.openingCredit())));
        if (!priorLines.isEmpty()) {
            rows.add(List.of("Prior-period documents (dated in months already filed — original date)",
                    "Net", "VAT"));
            for (VatPriorPeriodDto.Line l : priorLines) {
                rows.add(List.of("  " + l.originalDate() + "  " + scheduleType(l.documentType())
                                + " " + nullToEmpty(l.documentNumber())
                                + (l.partyName() != null ? " — " + l.partyName() : "")
                                + (l.originalReturn() != null
                                        ? "  (month filed on " + l.originalReturn() + ")" : ""),
                        fmtAmt(l.net()), fmtAmt(l.vat())));
            }
        }

        List<String> totalsRow = List.of("Net VAT — " + netLabel(r.netVat()), "",
                fmtAmt(r.netVat()));

        List<String> footer = new ArrayList<>();
        if (r.closingCredit() != null && r.closingCredit().signum() > 0) {
            footer.add("Credit carried forward to next period: " + fmtAmt(r.closingCredit()));
        }
        if (nonZero(r.penaltyAmount()) || nonZero(r.interestAmount())) {
            footer.add("Penalty: " + fmtAmt(orZero(r.penaltyAmount()))
                    + "    Interest: " + fmtAmt(orZero(r.interestAmount()))
                    + "  (not included in Net VAT above)");
        }
        if (r.paidAt() != null) {
            footer.add("Paid: " + fmtAmt(r.paidAmount())
                    + (r.paymentReference() != null ? "    Ref: " + r.paymentReference() : ""));
        }
        footer.add(ExportLetterhead.printFootprint(company, now));

        return new TabularRenderModel("VAT Return " + nullToEmpty(r.returnNumber()), headerLines,
                ExportLetterhead.generatedAt(now), columns, rows, totalsRow, footer,
                head != null ? head.logoDataUri() : null);
    }

    /**
     * A schedule as a flat table: one row per document, amounts as plain numbers (no thousands
     * separators) so a CSV loads straight into a spreadsheet or an upload template.
     */
    static TabularRenderModel flattenSchedule(VatScheduleDto s, boolean sales,
                                              ExportLetterhead.Letterhead head, ZonedDateTime now) {
        ReportCompanyHeaderDto company = head != null ? head.company() : null;
        List<String> headerLines = new ArrayList<>(ExportLetterhead.companyLines(company));
        headerLines.add("VAT Return No: " + nullToEmpty(s.returnNumber())
                + "    Period: " + s.periodStart() + " to " + s.periodEnd());
        headerLines.add(s.status() == VatReturnStatus.FILED
                ? "Status: FILED" : "Status: DRAFT — not yet filed; figures may still change");

        List<Column> columns = new ArrayList<>(List.of(
                new Column("Date", Align.LEFT),
                new Column("Type", Align.LEFT),
                new Column(sales ? "Invoice / Note No" : "Supplier Invoice No", Align.LEFT)));
        if (!sales) {
            columns.add(new Column("Our Ref", Align.LEFT));
        }
        columns.addAll(List.of(
                new Column(sales ? "Customer" : "Supplier", Align.LEFT),
                new Column("TIN", Align.LEFT),
                new Column("VRN", Align.LEFT),
                new Column("Net Amount", Align.RIGHT),
                new Column("VAT", Align.RIGHT)));
        if (sales) {
            columns.add(new Column("EFD / Fiscal No", Align.LEFT));
        }

        List<List<String>> rows = new ArrayList<>();
        for (VatScheduleDto.Row r : s.rows()) {
            List<String> cells = new ArrayList<>(List.of(
                    r.date() != null ? r.date().toString() : "",
                    scheduleType(r.documentType()),
                    nullToEmpty(r.documentNumber())));
            if (!sales) {
                cells.add(nullToEmpty(r.ourReference()));
            }
            cells.addAll(List.of(nullToEmpty(r.partyName()), nullToEmpty(r.tin()),
                    nullToEmpty(r.vrn()), plain(r.net()), plain(r.vat())));
            if (sales) {
                cells.add(nullToEmpty(r.fiscalNumber()));
            }
            rows.add(cells);
        }

        List<String> totals = new ArrayList<>();
        for (int i = 0; i < columns.size(); i++) {
            totals.add("");
        }
        int netCol = columns.size() - (sales ? 3 : 2);
        totals.set(0, "Total (" + s.rows().size() + ")");
        totals.set(netCol, plain(s.totalNet()));
        totals.set(netCol + 1, plain(s.totalVat()));

        List<String> footer = new ArrayList<>();
        footer.add(sales
                ? "Credit notes and voids are negative rows; the VAT total equals the return's output VAT."
                : "Debit notes are negative rows; the VAT total equals the return's input VAT.");
        if (s.rows().stream().anyMatch(r -> r.documentType() != null
                && r.documentType().startsWith("PRIOR_"))) {
            footer.add("Prior-period rows are documents dated in a month whose return was already "
                    + "filed when they were entered; they carry their original date.");
        }
        footer.add(ExportLetterhead.printFootprint(company, now));

        return new TabularRenderModel(
                (sales ? "VAT Sales Schedule " : "VAT Purchases Schedule ") + nullToEmpty(s.returnNumber()),
                headerLines, ExportLetterhead.generatedAt(now), columns, rows, totals, footer,
                head != null ? head.logoDataUri() : null);
    }

    private static String scheduleType(String t) {
        if (t == null) {
            return "";
        }
        if (t.startsWith("PRIOR_")) {
            return scheduleType(t.substring("PRIOR_".length())) + " (prior period)";
        }
        return switch (t) {
            case "INVOICE"     -> "Invoice";
            case "VOID"        -> "Void";
            case "CREDIT_NOTE" -> "Credit note";
            case "BILL"        -> "Bill";
            case "DEBIT_NOTE"  -> "Debit note";
            case "CASH_EXPENSE" -> "Cash expense";
            default            -> t;
        };
    }

    private static String plain(BigDecimal v) {
        return v == null ? "" : v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    static String netLabel(BigDecimal net) {
        if (net == null || net.abs().compareTo(new BigDecimal("0.001")) <= 0) {
            return "Nil";
        }
        return net.signum() > 0 ? "Payable to TRA" : "Credit carried forward";
    }

    private static String bandLabel(String band) {
        if (band == null) {
            return "";
        }
        return switch (band) {
            case "STANDARD"   -> "Standard rated";
            case "ZERO_RATED" -> "Zero rated";
            case "EXEMPT"     -> "Exempt";
            default           -> band.replace('_', ' ');
        };
    }

    private static String bracketed(BigDecimal v) {
        return v == null ? "" : "(" + fmtAmt(v) + ")";
    }

    private static boolean nonZero(BigDecimal v) {
        return v != null && v.signum() != 0;
    }

    private static BigDecimal orZero(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }
}
