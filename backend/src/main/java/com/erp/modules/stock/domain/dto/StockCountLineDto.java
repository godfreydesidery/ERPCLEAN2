package com.erp.modules.stock.domain.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Response DTO for a single stock count line (ADR-0028 D-6).
 *
 * <p>Blind count: for a caller who may not post counts, {@code systemQty}, {@code varianceQty},
 * {@code unitCostAmount} and {@code varianceValue} are null — the counter sees what to count,
 * not what the books say (see {@link StockCountDto#valuesHidden()}).
 */
public record StockCountLineDto(
        Long id,
        String uid,
        short lineNo,
        Long productId,
        String productCode,
        String productName,
        String unitName,
        BigDecimal systemQty,
        BigDecimal countedQty,
        BigDecimal varianceQty,
        BigDecimal unitCostAmount,
        BigDecimal varianceValue,
        String reasonCode,
        String movementUid,
        String currency,
        /** Additive (STK-08): the product's uid, so the count screen can offer its pack sizes. */
        String productUid,
        /**
         * Additive: every barcode registered for the product (primary first), so the count screen
         * can find a line by scanning or typing any of them. Never null.
         */
        List<String> barcodes
) {}
