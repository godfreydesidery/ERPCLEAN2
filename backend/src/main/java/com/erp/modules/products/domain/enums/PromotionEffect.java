package com.erp.modules.products.domain.enums;

/**
 * The effect a promotion applies to a line price (ADR-0029 D-6, FR-SD-11).
 * PERCENT_DISCOUNT = reduce the base price by a %; AMOUNT_DISCOUNT = reduce by a fixed amount;
 * OVERRIDE_PRICE   = replace the unit price entirely.
 */
public enum PromotionEffect {
    PERCENT_DISCOUNT,
    AMOUNT_DISCOUNT,
    OVERRIDE_PRICE,
    /** ADR-0086: buy X, get Y of the cheapest units free or part-off. */
    BUY_X_GET_Y,
    /** ADR-0086: N units, mix and match, for one price. */
    N_FOR_PRICE
}
