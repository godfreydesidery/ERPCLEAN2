package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * ADR-0076: answer to a manager's "Post sale" on a held offline sale whose shift was already
 * closed.
 *
 * @param review             the review row, now acknowledged ("Posted as INV-...")
 * @param invoiceUid         the invoice the sale was booked as
 * @param invoiceNumber      its number
 * @param flags              review flags the sale raised (PRICE_DIFFERENCE, NEGATIVE_STOCK, ...)
 * @param cashReclassAmount  the sale's cash moved out of cash over/short (zero without cash)
 * @param fromCashOverAmount the part taken from the shift's remaining cash over
 * @param toCashShortAmount  the remainder, shown as a cash shortage
 * @param glPending          true when the cash journal waits in the GL posting exceptions (its
 *                           date is in a closed accounting period)
 */
public record PostedHeldSaleDto(
        PosOfflineReviewDto review,
        String invoiceUid,
        String invoiceNumber,
        List<String> flags,
        BigDecimal cashReclassAmount,
        BigDecimal fromCashOverAmount,
        BigDecimal toCashShortAmount,
        boolean glPending
) {}
