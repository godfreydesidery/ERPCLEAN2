package com.erp.modules.reporting.domain.dto;

import java.math.BigDecimal;

/**
 * One input the cash forecast was built from, listed so the reader can see — and challenge —
 * where every figure came from (G-60).
 *
 * @param key       stable identifier for the web, e.g. {@code AR_DUE}
 * @param label     what it is, in the owner's words
 * @param amount    its total in the base currency
 * @param itemCount how many documents or occurrences it covers
 * @param included  true when the amount is inside the weekly figures; false for context only
 *                  (due after the horizon, on hold, in dispute)
 * @param basis     how it was read or projected
 */
public record CashForecastInputDto(
        String     key,
        String     label,
        BigDecimal amount,
        int        itemCount,
        boolean    included,
        String     basis
) {}
