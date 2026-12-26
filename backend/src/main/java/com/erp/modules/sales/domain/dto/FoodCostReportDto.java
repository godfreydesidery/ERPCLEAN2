package com.erp.modules.sales.domain.dto;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import java.math.BigDecimal;
import java.util.List;

/**
 * Food cost against sales (ADR-0085 B-5). Sales are without VAT, service charge and delivery fee, and
 * net of returns. A cost that is not known is null, and {@code foodCostPercent} leaves those sales
 * ({@code unknownCostSales}) out rather than counting them as free.
 */
public record FoodCostReportDto(ReportCompanyHeaderDto company, String fromDate, String toDate,
                                String branchUid, String currency, String generatedAt,
                                BigDecimal sales, BigDecimal foodCost, BigDecimal foodCostPercent,
                                BigDecimal unknownCostSales, BigDecimal waste,
                                BigDecimal wastePercent, BigDecimal staffMeals,
                                List<Category> byCategory, List<Dish> byDish) {

    public record Category(String category, BigDecimal sales, BigDecimal foodCost,
                           BigDecimal foodCostPercent) {
    }

    public record Dish(String productUid, String productName, String category, BigDecimal quantity,
                       BigDecimal sales, BigDecimal foodCost, BigDecimal foodCostPercent) {
    }
}
