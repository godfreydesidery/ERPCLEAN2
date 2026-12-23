package com.erp.modules.reporting.domain.dto;

import java.math.BigDecimal;

/**
 * One row of the management pack's P&amp;L (G-60, PF-14): the month, the month before and the
 * year to date side by side.
 *
 * @param kind  {@code SECTION} (a heading, no figures), {@code LINE} (one account),
 *              {@code SUBTOTAL} (a section total) or {@code TOTAL} (gross or net profit)
 * @param code  the account code for a {@code LINE}, else null
 */
public record PackPnlLineDto(
        String     kind,
        String     code,
        String     label,
        BigDecimal month,
        BigDecimal priorMonth,
        BigDecimal yearToDate
) {}
