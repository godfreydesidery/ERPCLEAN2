package com.erp.modules.purchases.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * What a supplier delivered last time, to start the next receipt from (ADR-0093). Holds only items
 * that can still be received; {@code leftOut} counts the ones since switched off.
 */
public record LastReceiptDto(String receiptNumber, Instant receivedAt, String currency, int leftOut,
                             List<Line> lines) {

    public record Line(String productUid, String productCode, String productName, String unitUid,
                       String unitName, BigDecimal qty, BigDecimal unitCostAmount) {}
}
