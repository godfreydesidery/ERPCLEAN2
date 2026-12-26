package com.erp.modules.stock.domain.dto;

import java.math.BigDecimal;

/**
 * How many units of a tracked item the active branch holds at one location, and how many of
 * them have an IMEI / serial number on file (ADR-0078).
 *
 * @param unregistered units still without a number; these cannot be sold until they have one
 * @param surplus      numbers on file beyond the stock on hand; those units left unrecorded, so their
 *                     numbers must be taken off file before the count can be trusted
 */
public record SerialStockStatusDto(
        String productUid,
        String productName,
        BigDecimal onHand,
        long registered,
        BigDecimal unregistered,
        BigDecimal surplus
) {
}
