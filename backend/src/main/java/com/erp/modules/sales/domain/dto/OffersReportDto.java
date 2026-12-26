package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * What each offer sold and gave away in a period (ADR-0086), net of till returns, in the company's
 * currency. Sales and margin are without VAT, the saving with VAT. Cost and margin are null when the
 * caller may not see cost, or when the cost of some goods was never recorded.
 */
public record OffersReportDto(
        String currency,
        List<OffersReportRowDto> rows,
        BigDecimal totalSaving,
        BigDecimal totalSales,
        BigDecimal totalCost,
        BigDecimal totalMargin) {}
