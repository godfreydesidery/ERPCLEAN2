package com.erp.modules.products.domain.dto;

import java.math.BigDecimal;

/**
 * What one line gets: a quantity price (new unit price), an offer (a saving in the price's VAT
 * basis), or neither. Never both.
 */
public record OfferResultDto(int index, boolean quantityPrice, OfferRuleDto offer, BigDecimal discount) {
}
