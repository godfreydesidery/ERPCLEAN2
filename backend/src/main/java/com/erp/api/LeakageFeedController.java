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
import com.erp.modules.sales.domain.dto.LeakageFeedDto;
import com.erp.modules.sales.domain.dto.LeakageFeedDto.Event;
import com.erp.modules.sales.domain.dto.LeakageFeedDto.TypeTotal;
import com.erp.modules.sales.service.LeakageFeedQuery;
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
 * Leakage feed (G-29) — voids, returns, discounts, comps, paid-outs, till over/short, kitchen
 * voids, product price and cost changes and stock written off, newest first, for a date range and
 * branch. Read-only.
 *
 * <p>Gated {@code POS.CASHUP.VIEW}, the cashier exceptions report's code: it shows every cashier's
 * till. Export also needs {@code REPORT.EXPORT}.
 */
@RestController
@RequestMapping("/api/v1/reports/leakage")
public class LeakageFeedController {

    static final Map<String, String> TYPE_LABELS = Map.ofEntries(
            Map.entry("VOID_SALE", "Voided sale"),
            Map.entry("RETURN", "Return"),
            Map.entry("DISCOUNT", "Discount"),
            Map.entry("COMPLIMENTARY", "Complimentary"),
            Map.entry("PAID_OUT", "Paid out"),
            Map.entry("TILL_OVER", "Till over"),
            Map.entry("TILL_SHORT", "Till short"),
            Map.entry("KITCHEN_VOID", "Kitchen void"),
            Map.entry("PRICE_CHANGE", "Price change"),
            Map.entry("COST_CHANGE", "Cost change"),
            Map.entry("STOCK_WRITE_OFF", "Stock written off"));

    private final LeakageFeedQuery query;
    private final TabularExporter  exporter;

    /** RPT-05: export headers state the real branch scope (setter-injected). */
    private BranchReadGuard branchGuard;

    public LeakageFeedController(LeakageFeedQuery query, TabularExporter exporter) {
        this.query    = query;
        this.exporter = exporter;
    }

    @org.springframework.beans.factory.annotation.Autowired
    void setBranchGuard(BranchReadGuard branchGuard) {
        this.branchGuard = branchGuard;
    }

    @GetMapping
    @PreAuthorize("@perm.has('POS.CASHUP.VIEW')")
    public LeakageFeedDto leakageFeed(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) String type) {
        return query.feed(RequestContext.get().companyId(), fromDate, toDate, branchUid, type);
    }

    @GetMapping("/export")
    @PreAuthorize("@perm.has('POS.CASHUP.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportLeakageFeed(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        LeakageFeedDto dto = query.feed(RequestContext.get().companyId(), fromDate, toDate,
                branchUid, type);
        ExportResult result = exporter.export(
                BranchScopeHeader.apply(flatten(dto), branchGuard, branchUid), format);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(result.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + result.filename() + "\"")
                .body(result.content());
    }

    // -------------------------------------------------------------------------

    static String label(String type) {
        return TYPE_LABELS.getOrDefault(type, text(type));
    }

    static TabularRenderModel flatten(LeakageFeedDto dto) {
        List<String> head = new ArrayList<>(ReportExportFormat.companyLines(dto.company()));
        head.add("From " + dto.fromDate() + " To " + dto.toDate());
        head.add("Events: " + (dto.type() != null ? label(dto.type()) : "All types"));
        for (TypeTotal t : dto.totals()) {
            head.add(label(t.type()) + ": " + t.count()
                    + (t.amount() != null ? "  (" + amount(t.amount()) + ")" : ""));
        }
        head.add("Till events count against the cashier of the session; price, cost and stock"
                + " changes against the person who made them. Write-offs are valued at cost.");
        if (dto.eventsTruncated()) {
            head.add("Only the latest " + dto.eventLimit() + " events are listed; narrow the dates,"
                    + " the branch or the type to see the rest.");
        }
        List<Column> columns = List.of(
                new Column("When (UTC)", Align.LEFT),
                new Column("Type", Align.LEFT),
                new Column("Who", Align.LEFT),
                new Column("Branch", Align.LEFT),
                new Column("Reference", Align.LEFT),
                new Column("Amount", Align.RIGHT),
                new Column("Was", Align.RIGHT),
                new Column("Qty", Align.RIGHT),
                new Column("Reason / note", Align.LEFT),
                new Column("Done by", Align.LEFT),
                new Column("Authorised by", Align.LEFT));
        List<List<String>> rows = new ArrayList<>(dto.events().size());
        for (Event e : dto.events()) {
            rows.add(List.of(
                    text(e.at()), label(e.type()), text(e.personName()), text(e.branchName()),
                    text(e.reference()),
                    e.amount() != null ? amount(e.amount()) : "",
                    e.previousAmount() != null ? amount(e.previousAmount()) : "",
                    e.quantity() != null ? quantity(e.quantity()) : "",
                    text(e.reason()), text(e.actorName()), text(e.authorisedBy())));
        }
        return new TabularRenderModel("Leakage Feed", head, dto.generatedAt(), columns, rows,
                null);
    }
}
