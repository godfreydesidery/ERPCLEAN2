package com.erp.modules.sales.domain.dto;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import java.math.BigDecimal;
import java.util.List;

/**
 * What was used of each stock item against what the recipes say (ADR-0085 B-5).
 * {@code actualUse = opening + received + transfers - closing} and
 * {@code difference = actualUse - expectedUse - waste - staffMeals}: above 0 means stock is missing.
 * Without a count in the period ({@code counted} false) stock can only show what was recorded, so
 * the difference says little.
 */
public record IngredientUseReportDto(ReportCompanyHeaderDto company, String fromDate, String toDate,
                                     String branchUid, String category, String currency,
                                     List<Row> rows, Totals totals, String generatedAt) {

    /** {@code differenceValue} is at today's average cost, null while the item has none. */
    public record Row(String productUid, String productName, String unitName, BigDecimal opening,
                      BigDecimal received, BigDecimal transfers, BigDecimal closing,
                      BigDecimal actualUse, BigDecimal expectedUse, BigDecimal waste,
                      BigDecimal staffMeals, BigDecimal difference, BigDecimal differenceValue,
                      boolean counted) {
    }

    public record Totals(BigDecimal differenceValue) {
    }
}
