package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/**
 * What a till shows when a named customer is picked (G-44): what they owe, how much of it is
 * overdue, their credit limit and what is left of it, and whether they may buy on account now.
 *
 * <p>All amounts are in {@code currency}, the company base currency. {@code outstanding} is the AR
 * balance (open invoices less money held on account); {@code overdue} is the part of the
 * base-currency open invoices that is past its due date. {@code creditLimit} and {@code available}
 * are {@code null} when the customer has no limit set. {@code message} is one friendly sentence
 * explaining why credit is not allowed, or {@code null}.
 */
public record PosCustomerAccountDto(
        String customerUid,
        String customerName,
        String customerKind,
        boolean creditAllowed,
        boolean onHold,
        String holdReason,
        String currency,
        BigDecimal outstanding,
        BigDecimal overdue,
        BigDecimal creditLimit,
        BigDecimal available,
        String message
) {}
