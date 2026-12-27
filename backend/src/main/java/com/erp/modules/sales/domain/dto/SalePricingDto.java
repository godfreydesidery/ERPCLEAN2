package com.erp.modules.sales.domain.dto;

import java.time.Instant;
import java.util.List;

/**
 * How a sale's lines are to be priced once they are all on it (ADR-0086).
 *
 * @param offers       apply offers and quantity prices
 * @param at           when the sale is priced
 * @param orderedAt    when each line was ordered, in line order (restaurant); null = {@code at}
 * @param billDiscount a discount off the whole bill, or null
 */
public record SalePricingDto(
        boolean offers, Instant at, List<Instant> orderedAt, BillDiscountRequest billDiscount
) {
}
