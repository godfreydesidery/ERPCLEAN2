package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/**
 * One waiter's paid bills over the period (J COB 2026-10-30). Money is in the base currency.
 * {@code amount} is the food; the service charge and delivery fee on the bills stand apart
 * (ADR-0085 A-4), so a bill's total is the three together.
 */
public record WaiterSalesRowDto(
        String     waiterUid,
        String     waiterName,
        long       bills,
        long       guests,
        BigDecimal amount,
        BigDecimal averageBill,
        BigDecimal serviceCharge,
        BigDecimal deliveryFee) {}
