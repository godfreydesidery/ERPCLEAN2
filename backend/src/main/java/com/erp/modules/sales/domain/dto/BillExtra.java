package com.erp.modules.sales.domain.dto;

import com.erp.modules.products.domain.enums.PriceSource;
import java.math.BigDecimal;

/**
 * A line the SERVER adds to a restaurant sale (ADR-0085 A-3): the service charge or the delivery
 * fee. Sold as {@code productId}, one unit at exactly {@code grossAmount} including VAT; it needs no
 * price list and is never discounted. Never accepted from a client.
 */
public record BillExtra(PriceSource kind, Long productId, BigDecimal grossAmount) {

    public BillExtra {
        if (kind == null || !kind.isBillExtra()) {
            throw new IllegalArgumentException("Not a service charge or a delivery fee.");
        }
        if (productId == null || grossAmount == null || grossAmount.signum() <= 0) {
            throw new IllegalArgumentException("A bill charge needs an item and an amount.");
        }
    }
}
