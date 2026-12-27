package com.erp.api;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.ExportResult;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.erp.modules.sales.domain.dto.FoodCostReportDto;
import com.erp.modules.sales.domain.dto.IngredientUseReportDto;
import com.erp.modules.sales.service.FoodCostQuery;
import com.erp.modules.sales.service.IngredientUseQuery;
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
 * Ingredient use and food cost (ADR-0085 B-5). Gated like the other restaurant reports, and also by
 * {@code INVENTORY.VALUATION.VIEW} because every figure is about cost.
 */
@RestController
@RequestMapping("/api/v1/reports/restaurant")
public class RestaurantCostReportController {

    private final IngredientUseQuery ingredientUse;
    private final FoodCostQuery      foodCost;
    private final TabularExporter    exporter;
    private final BranchReadGuard    branchGuard;

    public RestaurantCostReportController(IngredientUseQuery ingredientUse, FoodCostQuery foodCost,
                                          TabularExporter exporter, BranchReadGuard branchGuard) {
        this.ingredientUse = ingredientUse;
        this.foodCost = foodCost;
        this.exporter = exporter;
        this.branchGuard = branchGuard;
    }

    @GetMapping("/ingredient-use")
    @PreAuthorize("@perm.has('SALES.INVOICE.VIEW') and @perm.has('INVENTORY.VALUATION.VIEW')")
    public IngredientUseReportDto ingredientUse(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) String category) {
        return ingredientUse.ingredientUse(companyId(), from, to, branchUid, category);
    }

    @GetMapping("/ingredient-use/export")
    @PreAuthorize("@perm.has('SALES.INVOICE.VIEW') and @perm.has('INVENTORY.VALUATION.VIEW')"
            + " and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportIngredientUse(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        Long companyId = companyId();
        IngredientUseReportDto dto =
                ingredientUse.ingredientUse(companyId, from, to, branchUid, category);
        List<String> header = header(dto.company(), dto.fromDate(), dto.toDate(),
                branchGuard.scopeHeaderLine(companyId, branchUid), dto.currency());
        if (dto.category() != null) {
            header.add("Category: " + dto.category());
        }
        header.add("A difference above 0 means stock is missing. It can only be trusted for items"
                + " counted in the period.");
        List<List<String>> rows = new ArrayList<>();
        for (IngredientUseReportDto.Row r : dto.rows()) {
            rows.add(List.of(text(r.productName()), text(r.unitName()), qty(r.opening()),
                    qty(r.received()), qty(r.transfers()), qty(r.closing()), qty(r.actualUse()),
                    qty(r.expectedUse()), qty(r.waste()), qty(r.staffMeals()), qty(r.difference()),
                    amt(r.differenceValue()), r.counted() ? "Yes" : "No"));
        }
        return download(exporter.export(new TabularRenderModel("Ingredient Use", header,
                dto.generatedAt(),
                List.of(new Column("Item", Align.LEFT), new Column("Unit", Align.LEFT),
                        right("Opening"), right("Received"), right("Transfers"), right("Closing"),
                        right("Used"), right("Expected"), right("Waste"), right("Staff meals"),
                        right("Difference"), right("Value"), new Column("Counted", Align.LEFT)),
                rows,
                List.of("TOTAL", "", "", "", "", "", "", "", "", "", "",
                        amt(dto.totals().differenceValue()), "")), format));
    }

    @GetMapping("/food-cost")
    @PreAuthorize("@perm.has('SALES.INVOICE.VIEW') and @perm.has('INVENTORY.VALUATION.VIEW')")
    public FoodCostReportDto foodCost(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String branchUid) {
        return foodCost.foodCost(companyId(), from, to, branchUid);
    }

    @GetMapping("/food-cost/export")
    @PreAuthorize("@perm.has('SALES.INVOICE.VIEW') and @perm.has('INVENTORY.VALUATION.VIEW')"
            + " and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportFoodCost(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String branchUid,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        Long companyId = companyId();
        FoodCostReportDto dto = foodCost.foodCost(companyId, from, to, branchUid);
        List<String> header = header(dto.company(), dto.fromDate(), dto.toDate(),
                branchGuard.scopeHeaderLine(companyId, branchUid), dto.currency());
        header.add("Waste: " + amt(dto.waste()) + (dto.wastePercent() == null ? ""
                : " (" + qty(dto.wastePercent()) + "% of sales)")
                + "   Staff meals: " + amt(dto.staffMeals()));
        if (dto.unknownCostSales().signum() != 0) {
            header.add("Sales of " + amt(dto.unknownCostSales())
                    + " have no known cost. The food cost % leaves them out.");
        }
        List<List<String>> rows = new ArrayList<>();
        for (FoodCostReportDto.Category c : dto.byCategory()) {
            rows.add(List.of(c.category() + " total", "", "", amt(c.sales()), cost(c.foodCost()),
                    percent(c.foodCostPercent())));
            for (FoodCostReportDto.Dish d : dto.byDish()) {
                if (c.category().equals(d.category())) {
                    rows.add(List.of(text(d.category()), text(d.productName()), qty(d.quantity()),
                            amt(d.sales()), cost(d.foodCost()), percent(d.foodCostPercent())));
                }
            }
        }
        return download(exporter.export(new TabularRenderModel("Food Cost", header,
                dto.generatedAt(),
                List.of(new Column("Category", Align.LEFT), new Column("Item", Align.LEFT),
                        right("Qty"), right("Sales without VAT"), right("Food cost"),
                        right("Food cost %")),
                rows,
                List.of("TOTAL", "", "", amt(dto.sales()), cost(dto.foodCost()),
                        percent(dto.foodCostPercent()))), format));
    }

    private static Column right(String name) {
        return new Column(name, Align.RIGHT);
    }

    private static Long companyId() {
        return RequestContext.get() != null ? RequestContext.get().companyId() : null;
    }

    private static List<String> header(ReportCompanyHeaderDto c, String fromDate, String toDate,
                                       String scopeLine, String currency) {
        List<String> lines = new ArrayList<>();
        lines.add(c.name());
        if (c.taxId() != null && !c.taxId().isBlank()) {
            lines.add("TIN: " + c.taxId());
        }
        lines.add("From " + fromDate + " To " + toDate);
        if (scopeLine != null && !scopeLine.isBlank()) {
            lines.add(scopeLine);
        }
        lines.add("Amounts in " + currency);
        return lines;
    }

    private static String text(String s) {
        return s != null ? s : "";
    }

    private static String amt(BigDecimal v) {
        return v != null ? String.format("%,.2f", v) : "";
    }

    private static String cost(BigDecimal v) {
        return v != null ? amt(v) : "Not known";
    }

    private static String percent(BigDecimal v) {
        return v != null ? v.toPlainString() + "%" : "";
    }

    private static String qty(BigDecimal v) {
        return v != null ? v.stripTrailingZeros().toPlainString() : "";
    }

    private static ResponseEntity<byte[]> download(ExportResult result) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(result.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + result.filename() + "\"")
                .body(result.content());
    }
}
