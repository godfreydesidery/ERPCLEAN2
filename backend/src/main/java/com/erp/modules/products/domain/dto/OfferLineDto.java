package com.erp.modules.products.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A basket line that may take an offer.
 *
 * @param index         the caller's line number, echoed back
 * @param baseUnit      whether {@code unitId} is the item's base unit
 * @param unitPrice     list or branch price per line unit, in the price's VAT basis
 * @param tierUnitPrice quantity price per line unit; null when none applies
 * @param orderedAt     company time that decides which offers are running for this line
 * @param weighed       sold by weight: no multi-buy
 */
public record OfferLineDto(
        int index, Long productId, Long unitId, boolean baseUnit, BigDecimal quantity,
        BigDecimal unitPrice, BigDecimal tierUnitPrice, LocalDateTime orderedAt, boolean weighed
) {
}
