package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/**
 * A completed exchange (ADR-0080): the return, the new sale, and what the drawer owes whom.
 *
 * @param refundAmount what the returned items were worth, counted towards the new sale
 * @param newSaleTotal the new sale's gross total
 * @param difference   {@code newSaleTotal - refundAmount}: above zero the customer paid this much
 *                     more, below zero they were owed it
 * @param cashToHand   the cash to hand the customer now: the refund plus what they paid on top, less
 *                     the new total
 */
public record PosExchangeDto(
        PosSaleReturnDto itemReturn,
        SalesInvoiceDto sale,
        BigDecimal refundAmount,
        BigDecimal newSaleTotal,
        BigDecimal difference,
        BigDecimal cashToHand
) {
}
