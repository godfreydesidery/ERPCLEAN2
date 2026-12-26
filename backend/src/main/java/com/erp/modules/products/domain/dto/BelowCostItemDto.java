package com.erp.modules.products.domain.dto;

import java.math.BigDecimal;

/**
 * An item an offer takes to or below cost (ADR-0086). {@code offerUnitPrice} is what one
 * {@code unitName} sells for with the offer, in the price list's VAT basis. Cost is not shown.
 */
public record BelowCostItemDto(Long productId, String productUid, String productName,
                               String unitName, BigDecimal offerUnitPrice) {
}
