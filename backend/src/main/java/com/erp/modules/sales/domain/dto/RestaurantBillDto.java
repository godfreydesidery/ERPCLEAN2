package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * The bill (ADR-0065 D-7): NOT a receipt and non-fiscal. Priced by the same rules and arithmetic
 * the sale will use, so {@code grossTotal} is what payment charges. Identical items across rounds
 * are combined into one line. {@code printCount} above 1 means the till prints "REPRINT n".
 *
 * @param unsentLineCount items on the bill that never went to a prep station — the till may ask
 *                        "send first?"
 * @param customerName    who is at the table, as typed; printed under the table when given
 */
public record RestaurantBillDto(
        String orderUid,
        String orderNumber,
        RestaurantOrderType orderType,
        String tableName,
        Short guestCount,
        String serverName,
        Instant billedAt,
        int printCount,
        String currency,
        List<Line> lines,
        BigDecimal netTotal,
        BigDecimal vatTotal,
        BigDecimal grossTotal,
        int unsentLineCount,
        String customerName,
        /** ADR-0085 A-3: worked out by the server, in the totals but not repeated in the lines. */
        BigDecimal serviceChargePercent,
        BigDecimal serviceChargeAmount,
        boolean serviceChargeRemoved,
        BigDecimal deliveryFeeAmount,
        /** A booking deposit that could still be used on this bill; 0 when there is none. */
        BigDecimal depositAvailable,
        /** {@code grossTotal} less {@code depositAvailable}, never below zero. */
        BigDecimal amountDue,
        /** ADR-0086: what offers take off, VAT included; 0 when none. */
        BigDecimal offerSaving
) {
    /**
     * {@code unitPrice} and {@code amount} are VAT-inclusive and already less any offer, whose name
     * and saving are given (null and 0 when none).
     */
    public record Line(String productName, String unitName, BigDecimal quantity,
                       BigDecimal unitPrice, BigDecimal amount, String offerName,
                       BigDecimal offerSaving) {}
}
