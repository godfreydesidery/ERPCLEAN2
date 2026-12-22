package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/**
 * An order not yet paid: still OPEN, or BILLED (bill printed) and waiting for payment.
 * {@code billedAmount} is the printed bill's total, null until a bill is printed.
 * {@code ageMinutes} is how long the order has been open, in whole minutes, as of the report
 * (RST-G21: a bill that has waited hours is a walk-out risk).
 */
public record RestaurantPendingBillRowDto(
        String     orderUid,
        String     orderNumber,
        String     servedAt,
        String     waiterName,
        String     status,
        String     openedAt,
        String     billedAt,
        BigDecimal items,
        BigDecimal billedAmount,
        long       ageMinutes) {}
