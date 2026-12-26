package com.erp.modules.sales.domain.dto;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import java.math.BigDecimal;
import java.util.List;

/**
 * Stock and Sales by Variant: each variant group with its total and the split per variant.
 *
 * @param stockVisible     false when the caller may not see stock; every on-hand figure is null
 * @param salesVisible     false when the caller may not see sales; every sales figure, the dates and
 *                         {@code totalSalesAmount} are null
 * @param branchLabel      the branches the figures really cover ("All branches", one name, or a
 *                         limited caller's own branches)
 * @param attributeFilter  the attribute value filtered on ("Colour: Black"), or null
 * @param attributeOptions the values in use, for the filter; sent here so that a report reader does
 *                         not also need the right to open the product screens
 */
public record VariantReportDto(
        ReportCompanyHeaderDto company,
        String fromDate,
        String toDate,
        String branchLabel,
        String groupSearch,
        String attributeFilter,
        String currency,
        boolean stockVisible,
        boolean salesVisible,
        List<VariantReportGroupDto> groups,
        int variantCount,
        BigDecimal totalSalesAmount,
        List<VariantReportValueOptionDto> attributeOptions,
        String generatedAt) {}
