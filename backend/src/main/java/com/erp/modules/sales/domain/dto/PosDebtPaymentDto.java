package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The result of a debt payment taken at the till (G-44) — everything the printed receipt needs.
 *
 * <p>{@code allocations} lists the invoices the money was applied to (oldest first);
 * {@code onAccount} is the part not applied to any invoice, held as credit for the customer.
 * {@code balanceAfter} is what the customer still owes, in the company base currency.
 */
public record PosDebtPaymentDto(
        String receiptUid,
        String receiptNumber,
        LocalDate receiptDate,
        String customerUid,
        String customerName,
        String currency,
        BigDecimal amount,
        String tenderType,
        String reference,
        List<Allocation> allocations,
        BigDecimal onAccount,
        BigDecimal balanceAfter,
        String sessionUid,
        String cashierName
) {
    /** One invoice the payment was applied to. */
    public record Allocation(String documentNumber, BigDecimal amount) {}
}
