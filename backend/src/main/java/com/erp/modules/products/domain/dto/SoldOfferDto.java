package com.erp.modules.products.domain.dto;

/**
 * An offer a till says it applied while it was offline.
 *
 * @param stood whether a till could have applied it then: a simple offer for everyone, not stopped
 *              before the sale
 */
public record SoldOfferDto(OfferRuleDto rule, boolean stood) {
}
