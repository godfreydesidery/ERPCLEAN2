package com.erp.modules.sales.domain.enums;

/** How a restaurant order is served (ADR-0065 D-5, ADR-0085). A dine-in order sits at a table. */
public enum RestaurantOrderType {
    DINE_IN,
    TAKEAWAY,
    /** Carried to the customer by a rider; the address and rider are on its delivery. */
    DELIVERY
}
