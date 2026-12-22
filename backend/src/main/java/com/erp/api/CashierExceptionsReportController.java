package com.erp.api;

import static com.erp.modules.reporting.export.ReportExportFormat.amount;
import static com.erp.modules.reporting.export.ReportExportFormat.quantity;
import static com.erp.modules.reporting.export.ReportExportFormat.text;

import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.ExportResult;
import com.erp.modules.reporting.export.ReportExportFormat;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.erp.modules.sales.domain.dto.CashierExceptionsReportDto;
import com.erp.modules.sales.domain.dto.CashierExceptionsReportDto.Event;
import com.erp.modules.sales.domain.dto.CashierExceptionsReportDto.Row;
import com.erp.modules.sales.service.CashierExceptionsReportQuery;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.RequestContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Cashier exceptions (G-29) — voids, returns, discounts, complimentary tenders, cash paid out and
 * till over/short per cashier, with the events behind them. Read-only.
 *
 * <p>Gated {@code POS.CASHUP.VIEW}, the cash-up's managers' code: like the Payment Summary it shows
 * every cashier's till company-wide, which {@code POS.SESSION.VIEW} (held by cashiers) must not.
 * Export also needs {@code REPORT.EXPORT}; {@code detail=true} exports the event list instead of
 * the per-cashier summary.
 */
@RestController
@RequestMapping("/api/v1/reports/cashier-exceptions")
public class CashierExceptionsReportController {

    private static final Map<String, String> TYPE_LABELS = Map.of(
            "VOID_SALE", "Voided sale",
            "RETURN", "Return",
            "DISCOUNT", "Discount",
            "COMPLIMENTARY", "Complimentary",
            "PAID_OUT", "Paid out",
            "TILL_OVER", "Till over",
            "TILL_SHORT", "Till short",
            "KITCHEN_VOID", "Kitchen void");

    private final CashierExceptionsReportQuery query;
    private final TabularExporter              exporter;

    /** RPT-05: export headers state the real branch scope (setter-injected). */
    private BranchReadGuard branchGuard;

    public CashierExceptionsReportController(CashierExceptionsReportQuery query,
                                             TabularExporter exporter) {
        this.query    = query;
        this.exporter = exporter;
    }

    @org.springframework.beans.factory.annotation.Autowired
    void setBranchGuard(BranchReadGuard branchGuard) {
        this.branchGuard = branchGuard;
    }

    @GetMapping
    @PreAuthorize("@perm.has('POS.CASHUP.VIEW')")
    public CashierExceptionsReportDto cashierExceptions(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) String cashierUid) {
        return query.report(RequestContext.get().companyId(), fromDate, toDate, branchUid,
                cashierUid);
    }

    @GetMapping("/export")
    @PreAuthorize("@perm.has('POS.CASHUP.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportCashierExceptions(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) String cashierUid,
            @RequestParam(defaultValue = "false") boolean detail,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        CashierExceptionsReportDto dto = query.report(RequestContext.get().companyId(),
                fromDate, toDate, branchUid, cashierUid);
        TabularRenderModel model = detail ? flattenEvents(dto) : flattenSummary(dto);
        return download(exporter.export(
                BranchScopeHeader.apply(model, branchGuard, branchUid), format));
    }

    // -------------------------------------------------------------------------

    private static List<String> head(CashierExceptionsReportDto dto) {
        List<String> lines = new ArrayList<>(ReportExportFormat.companyLines(dto.company()));
        lines.add("From " + dto.fromDate() + " To " + dto.toDate());
        lines.add("Branch: " + (dto.branchName() != null ? dto.branchName() : "All branches"));
        lines.add("Cashier: " + (dto.cashierName() != null ? dto.cashierName() : "All cashiers"));
        lines.add("Till events belong to the cashier of the session they happened in; kitchen voids"
                + " to the person who voided. Lines removed from a basket before payment are not"
                + " recorded.");
        return lines;
    }

    static TabularRenderModel flattenSummary(CashierExceptionsReportDto dto) {
        List<Column> columns = List.of(
                new Column("Cashier", Align.LEFT),
                new Column("Voids", Align.RIGHT),
                new Column("Void value", Align.RIGHT),
                new Column("Returns", Align.RIGHT),
                new Column("Return value", Align.RIGHT),
                new Column("Discounted sales", Align.RIGHT),
                new Column("Discount value", Align.RIGHT),
                new Column("Comps", Align.RIGHT),
                new Column("Comp value", Align.RIGHT),
                new Column("Paid out", Align.RIGHT),
                new Column("Paid-out value", Align.RIGHT),
                new Column("Till over", Align.RIGHT),
                new Column("Till short", Align.RIGHT),
                new Column("Kitchen voids", Align.RIGHT));
        List<List<String>> rows = new ArrayList<>(dto.rows().size());
        for (Row r : dto.rows()) {
            rows.add(summaryLine(text(r.cashierName()), r));
        }
        return new TabularRenderModel("Cashier Exceptions", head(dto), dto.generatedAt(),
                columns, rows, summaryLine("TOTAL", dto.totals()));
    }

    private static List<String> summaryLine(String label, Row r) {
        return List.of(label,
                String.valueOf(r.voidCount()), amount(r.voidAmount()),
                String.valueOf(r.returnCount()), amount(r.returnAmount()),
                String.valueOf(r.discountCount()), amount(r.discountAmount()),
                String.valueOf(r.compCount()), amount(r.compAmount()),
                String.valueOf(r.paidOutCount()), amount(r.paidOutAmount()),
                amount(r.overAmount()), amount(r.shortAmount()),
                String.valueOf(r.kitchenVoids()));
    }

    static TabularRenderModel flattenEvents(CashierExceptionsReportDto dto) {
        List<String> head = head(dto);
        if (dto.eventsTruncated()) {
            head.add("Only the latest " + dto.eventLimit() + " events are listed; narrow the dates"
                    + " or pick a cashier to see the rest.");
        }
        List<Column> columns = List.of(
                new Column("When (UTC)", Align.LEFT),
                new Column("Type", Align.LEFT),
                new Column("Cashier", Align.LEFT),
                new Column("Branch", Align.LEFT),
                new Column("Reference", Align.LEFT),
                new Column("Amount", Align.RIGHT),
                new Column("Qty", Align.RIGHT),
                new Column("Reason / note", Align.LEFT),
                new Column("Done by", Align.LEFT),
                new Column("Authorised by", Align.LEFT));
        List<List<String>> rows = new ArrayList<>(dto.events().size());
        for (Event e : dto.events()) {
            rows.add(List.of(
                    text(e.at()), TYPE_LABELS.getOrDefault(e.type(), text(e.type())),
                    text(e.cashierName()), text(e.branchName()), text(e.reference()),
                    e.amount() != null ? amount(e.amount()) : "",
                    e.quantity() != null ? quantity(e.quantity()) : "",
                    text(e.reason()), text(e.actorName()), text(e.authorisedBy())));
        }
        return new TabularRenderModel("Cashier Exception Events", head, dto.generatedAt(),
                columns, rows, null);
    }

    private static ResponseEntity<byte[]> download(ExportResult result) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(result.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + result.filename() + "\"")
                .body(result.content());
    }
}
