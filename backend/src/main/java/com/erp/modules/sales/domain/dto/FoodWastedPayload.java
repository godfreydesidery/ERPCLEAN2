package com.erp.modules.sales.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Payload of {@code RESTAURANT.FOOD.WASTED} (ADR-0085 B-2): items voided after they were made. The
 * stock module takes their ingredients out of stock.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FoodWastedPayload(String orderUid, String orderNumber, String reason, Instant voidedAt,
                                Long voidedBy, List<LineItem> lines) {

    /** {@code qtyInBase} is in the product's base unit. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LineItem(Long productId, String productUid, BigDecimal qtyInBase) { }
}
