package com.erp.modules.stock.domain.dto;

import java.math.BigDecimal;

/**
 * How many units of a tracked item the active branch holds at its default location, and how many of
 * them have an IMEI / serial number on file (ADR-0078).
 *
 * @param unregistered units still without a number; these cannot be sold until they have one
 */
public record SerialStockStatusDto(
        String productUid,
        String productName,
        BigDecimal onHand,
        long registered,
        BigDecimal unregistered
) {
}
