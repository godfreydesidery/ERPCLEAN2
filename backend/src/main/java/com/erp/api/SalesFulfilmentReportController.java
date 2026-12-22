package com.erp.api;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.ExportResult;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.erp.modules.sales.domain.dto.DeliveredNotInvoicedDto;
import com.erp.modules.sales.domain.dto.DeliveredNotInvoicedRowDto;
import com.erp.modules.sales.service.DeliveredNotInvoicedQuery;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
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
 * Order-fulfilment lists for the sales office — read-only.
 *
 * <ul>
 *   <li>Delivered not invoiced (S-02) — {@code SALES.DELIVERY.VIEW}, the deliveries screens' code:
 *       it lists delivery lines with their delivered and invoiced counters, which that screen shows.</li>
 * </ul>
 * Quantities only — no prices or costs. Every export also needs {@code REPORT.EXPORT}.
 */
@RestController
@RequestMapping("/api/v1/reports/sales-fulfilment")
public class SalesFulfilmentReportController {

    private final DeliveredNotInvoicedQuery deliveredNotInvoiced;
    private final TabularExporter           exporter;

    /** RPT-05: export headers state the real branch scope (setter-injected). */
    private BranchReadGuard branchGuard;

    public SalesFulfilmentReportController(DeliveredNotInvoicedQuery deliveredNotInvoiced,
                                           TabularExporter exporter) {
        this.deliveredNotInvoiced = deliveredNotInvoiced;
        this.exporter             = exporter;
    }

    @org.springframework.beans.factory.annotation.Autowired
    void setBranchGuard(BranchReadGuard branchGuard) {
        this.branchGuard = branchGuard;
    }

    // =========================================================================
    // Delivered not invoiced (S-02)
    // =========================================================================

    @GetMapping("/delivered-not-invoiced")
    @PreAuthorize("@perm.has('SALES.DELIVERY.VIEW')")
    public DeliveredNotInvoicedDto deliveredNotInvoiced(
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) String customerUid) {
        return deliveredNotInvoiced.report(companyId(), fromDate, toDate, branchUid, customerUid);
    }

    @GetMapping("/delivered-not-invoiced/export")
    @PreAuthorize("@perm.has('SALES.DELIVERY.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportDeliveredNotInvoiced(
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) String customerUid,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        DeliveredNotInvoicedDto dto = deliveredNotInvoiced.report(companyId(), fromDate, toDate,
                branchUid, customerUid);
        return download(exporter.export(BranchScopeHeader.apply(
                flattenDeliveredNotInvoiced(dto), branchGuard, branchUid), format));
    }

    static TabularRenderModel flattenDeliveredNotInvoiced(DeliveredNotInvoicedDto dto) {
        List<String> head = companyLines(dto.company());
        head.add("Delivered " + (dto.fromDate() != null ? "from " + dto.fromDate() + " " : "")
                + "to " + (dto.toDate() != null ? dto.toDate() : "today"));
        head.add(dto.branchName() != null ? "Branch: " + dto.branchName() : "All branches");
        if (dto.customerName() != null) head.add("Customer: " + dto.customerName());
        head.add("Uninvoiced = delivered - invoiced. Quantities are in each product's base unit.");

        List<Column> columns = List.of(
                new Column("Delivery", Align.LEFT),
                new Column("Date", Align.LEFT),
                new Column("Order", Align.LEFT),
                new Column("Customer", Align.LEFT),
                new Column("Code", Align.LEFT),
                new Column("Description", Align.LEFT),
                new Column("Delivered", Align.RIGHT),
                new Column("Invoiced", Align.RIGHT),
                new Column("Returned", Align.RIGHT),
                new Column("Uninvoiced", Align.RIGHT),
                new Column("Age (days)", Align.RIGHT));
        List<List<String>> rows = new ArrayList<>(dto.rows().size());
        for (DeliveredNotInvoicedRowDto r : dto.rows()) {
            rows.add(List.of(
                    nz(r.deliveryNumber()), nz(r.deliveryDate()), nz(r.orderNumber()),
                    nz(r.customerName()), nz(r.productCode()),
                    nz(r.productName()) + (r.unitLabel() != null ? " (" + r.unitLabel() + ")" : ""),
                    qty(r.deliveredQty()), qty(r.invoicedQty()), qty(r.returnedQty()),
                    qty(r.uninvoicedQty()), String.valueOf(r.ageDays())));
        }
        List<String> totals = List.of("TOTAL", dto.deliveries() + " delivery(ies)", "", "", "",
                dto.rows().size() + " line(s)", "", "", "", "", "");
        return new TabularRenderModel("Delivered Not Invoiced", head, dto.generatedAt(),
                columns, rows, totals);
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private static Long companyId() {
        return RequestContext.get().companyId();
    }

    static List<String> companyLines(ReportCompanyHeaderDto c) {
        List<String> lines = new ArrayList<>();
        if (c == null) {
            return lines;
        }
        if (c.name() != null) lines.add(c.name());
        StringBuilder address = new StringBuilder();
        for (String part : new String[] {c.addressLine1(), c.addressLine2(), c.city(), c.region(),
                c.country()}) {
            if (part != null && !part.isBlank()) {
                if (address.length() > 0) address.append(", ");
                address.append(part);
            }
        }
        if (address.length() > 0) lines.add(address.toString());
        if (c.contactPhone() != null) lines.add("Tel: " + c.contactPhone());
        if (c.taxId() != null) lines.add("TIN: " + c.taxId());
        if (c.vrn() != null) lines.add("VRN: " + c.vrn());
        return lines;
    }

    static String nz(String s) {
        return s != null ? s : "";
    }

    /** Up to 3 dp, trailing zeros dropped. */
    static String qty(BigDecimal v) {
        if (v == null) {
            return "";
        }
        BigDecimal scaled = v.setScale(3, java.math.RoundingMode.HALF_UP).stripTrailingZeros();
        if (scaled.scale() < 0) {
            scaled = scaled.setScale(0);
        }
        return String.format("%,." + scaled.scale() + "f", scaled);
    }

    private static ResponseEntity<byte[]> download(ExportResult result) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(result.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + result.filename() + "\"")
                .body(result.content());
    }
}
