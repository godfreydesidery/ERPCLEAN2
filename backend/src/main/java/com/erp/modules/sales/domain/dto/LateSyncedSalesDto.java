package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/**
 * ADR-0076 D-6: offline sales that reached the server after their shift was closed and were then
 * posted into it by a manager ("Late synced sales"). Derived, never stored: the invoices linked to
 * the shift whose {@code synced_at} is after the shift's close time.
 *
 * <p>The shift keeps its counted figures; the cash of these sales was already in the drawer when it
 * was counted, so it showed as cash over. {@code adjustedVarianceAmount} is the over/short once that
 * cash is explained: the counted variance minus the late sales' cash.
 *
 * @param count                  late sales posted into the shift
 * @param grossTotalAmount       their gross total, all tenders
 * @param cashAmount             their net cash tenders (amount less change)
 * @param adjustedVarianceAmount the shift's variance minus {@code cashAmount}; negative = short
 */
public record LateSyncedSalesDto(
        long count,
        BigDecimal grossTotalAmount,
        BigDecimal cashAmount,
        BigDecimal adjustedVarianceAmount
) {}
