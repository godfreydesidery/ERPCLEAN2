package com.erp.api;

import static com.erp.modules.reporting.export.ReportExportFormat.amount;
import static com.erp.modules.reporting.export.ReportExportFormat.quantity;
import static com.erp.modules.reporting.export.ReportExportFormat.text;

import com.erp.modules.products.domain.dto.VariantAttributeDto;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.ExportResult;
import com.erp.modules.reporting.export.ReportExportFormat;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.erp.modules.sales.domain.dto.VariantReportDto;
import com.erp.modules.sales.domain.dto.VariantReportGroupDto;
import com.erp.modules.sales.domain.dto.VariantReportRowDto;
import com.erp.modules.sales.service.VariantReportQuery;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.PermissionChecks;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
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
 * Stock and Sales by Variant (#489): each variant group with its total and the split per variant.
 *
 * <p>Stock figures need {@code STOCK.VIEW} and sales figures {@code SALES.INVOICE.VIEW}, the codes of
 * the Reorder Report and the Sales Report. Either one opens the report; the figures of the other are
 * left out of the response and the export, never sent and hidden on screen.
 */
@RestController
@RequestMapping("/api/v1/reports/variants")
public class VariantReportController {

    private static final String STOCK_PERMISSION = "STOCK.VIEW";
    private static final String SALES_PERMISSION = "SALES.INVOICE.VIEW";

    private final VariantReportQuery query;
    private final TabularExporter    exporter;
    private final PermissionChecks   perm;
    private final BranchReadGuard    branchGuard;

    public VariantReportController(VariantReportQuery query, TabularExporter exporter,
                                   PermissionChecks perm, BranchReadGuard branchGuard) {
        this.query       = query;
        this.exporter    = exporter;
        this.perm        = perm;
        this.branchGuard = branchGuard;
    }

    /**
     * @param fromDate required for a caller who sees sales; the stock side is always "now"
     * @param toDate   as {@code fromDate}, inclusive
     */
    @GetMapping
    @PreAuthorize("@perm.has('STOCK.VIEW') or @perm.has('SALES.INVOICE.VIEW')")
    public VariantReportDto variants(
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) String groupSearch,
            @RequestParam(required = false) String attributeValueUid) {
        return query.report(RequestContext.get().companyId(), fromDate, toDate, branchUid,
                groupSearch, attributeValueUid, perm.has(STOCK_PERMISSION),
                perm.has(SALES_PERMISSION));
    }

    /** The on-screen gate AND {@code REPORT.EXPORT}; the columns follow the same entitlements. */
    @GetMapping("/export")
    @PreAuthorize("(@perm.has('STOCK.VIEW') or @perm.has('SALES.INVOICE.VIEW'))"
            + " and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportVariants(
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) String groupSearch,
            @RequestParam(required = false) String attributeValueUid,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        VariantReportDto dto = variants(fromDate, toDate, branchUid, groupSearch,
                attributeValueUid);
        return download(exporter.export(flatten(dto, branchGuard.scopeHeaderLine(
                RequestContext.get().companyId(), branchUid)), format));
    }

    // -------------------------------------------------------------------------

    /** Package-private and static so the columns and totals are testable without a server. */
    static TabularRenderModel flatten(VariantReportDto dto, String scopeLine) {
        boolean stock = dto.stockVisible();
        boolean sales = dto.salesVisible();

        List<String> headerLines = new ArrayList<>(ReportExportFormat.companyLines(dto.company()));
        if (sales) {
            headerLines.add("Sales from " + dto.fromDate() + " To " + dto.toDate());
        }
        headerLines.add(scopeLine);
        if (dto.groupSearch() != null) {
            headerLines.add("Group name contains: " + dto.groupSearch());
        }
        if (dto.attributeFilter() != null) {
            headerLines.add("Only " + dto.attributeFilter());
        }
        headerLines.add("Quantities are in base units."
                + (stock ? " On hand is the stock at the time of printing." : "")
                + (sales ? " Sales include VAT, in " + text(dto.currency())
                        + ", less items returned at the till." : ""));
        if (dto.groups().stream().anyMatch(VariantReportGroupDto::mixedUnits)) {
            headerLines.add("A group whose variants use different units has no quantity total.");
        }

        List<Column> columns = new ArrayList<>(List.of(
                new Column("Group", Align.LEFT),
                new Column("Code", Align.LEFT),
                new Column("Name", Align.LEFT),
                new Column("Variant", Align.LEFT),
                new Column("Unit", Align.LEFT)));
        if (stock) {
            columns.add(new Column("On Hand", Align.RIGHT));
        }
        if (sales) {
            columns.add(new Column("Qty Sold", Align.RIGHT));
            columns.add(new Column("Sales Amount", Align.RIGHT));
        }

        List<List<String>> rows = new ArrayList<>();
        for (VariantReportGroupDto g : dto.groups()) {
            for (VariantReportRowDto v : g.variants()) {
                rows.add(line(dto, List.of(g.groupName(), text(v.productCode()),
                                text(v.productName()), attributes(v), text(v.baseUnit())),
                        v.onHand(), v.qtySold(), v.salesAmount()));
            }
            rows.add(line(dto, List.of(g.groupName(), "", "Group total", "", text(g.baseUnit())),
                    g.onHand(), g.qtySold(), g.salesAmount()));
        }

        // Only money is totalled across groups: their quantities may be in different units.
        List<String> totalsRow = sales
                ? line(dto, List.of("TOTAL", "", "", "", ""), null, null, dto.totalSalesAmount())
                : null;
        return new TabularRenderModel("Stock and Sales by Variant", headerLines,
                dto.generatedAt(), columns, rows, totalsRow);
    }

    private static List<String> line(VariantReportDto dto, List<String> labels, BigDecimal onHand,
                                     BigDecimal qtySold, BigDecimal salesAmount) {
        List<String> cells = new ArrayList<>(labels);
        if (dto.stockVisible()) {
            cells.add(quantity(onHand));
        }
        if (dto.salesVisible()) {
            cells.add(quantity(qtySold));
            cells.add(amount(salesAmount));
        }
        return cells;
    }

    private static String attributes(VariantReportRowDto v) {
        return v.attributes().stream().map(VariantAttributeDto::value)
                .collect(Collectors.joining(" / "));
    }

    private static ResponseEntity<byte[]> download(ExportResult result) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(result.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + result.filename() + "\"")
                .body(result.content());
    }
}
