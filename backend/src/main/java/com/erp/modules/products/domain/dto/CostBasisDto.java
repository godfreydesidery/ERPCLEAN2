package com.erp.modules.products.domain.dto;

import java.math.BigDecimal;

/**
 * What a typed cost is compared with (issue #598). Margins are worked out on the sale without VAT,
 * so a VAT-registered company types costs without VAT too.
 *
 * @param vatRegistered     whether the company is registered for VAT
 * @param standardRate      the standard VAT rate as a fraction (0.18); 0 when none is set up
 * @param sellingPriceNet   the selling price of the unit asked for, without VAT; null when unknown
 * @param currency          currency of that price
 */
public record CostBasisDto(
        boolean vatRegistered,
        BigDecimal standardRate,
        BigDecimal sellingPriceNet,
        String currency
) {
    /** True when selling at the current price would lose money on this cost. */
    public boolean belowCost(BigDecimal cost, String costCurrency) {
        return cost != null && sellingPriceNet != null
                && (costCurrency == null || costCurrency.equals(currency))
                && sellingPriceNet.compareTo(cost) < 0;
    }
}
