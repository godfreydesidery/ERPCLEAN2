package com.erp.modules.products.domain.dto;

import java.util.List;

/**
 * Products whose selling price changed since a date (#493), in product id order.
 *
 * @param productIds  at most the number asked for
 * @param nextAfterId pass as {@code afterId} to get the rest; null when there are no more
 */
public record ChangedPricesDto(List<Long> productIds, Long nextAfterId) {
}
