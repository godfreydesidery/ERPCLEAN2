package com.erp.modules.reporting.domain.dto;

import java.math.BigDecimal;

/**
 * One of the month's best-selling products in the management pack (G-60), from the Profitability
 * Report's own figures.
 *
 * @param netSales sales net of VAT, in the base currency
 * @param profit   net sales less cost of sales, or null when some of the stock sold had no cost yet
 *                 (never a made-up figure)
 */
public record PackTopProductDto(
        String     code,
        String     name,
        BigDecimal netSales,
        BigDecimal profit
) {}
