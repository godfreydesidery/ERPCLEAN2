package com.erp.modules.sales.domain.enums;

/** Where a delivery order is (ADR-0085 C-4): in the kitchen, with the rider, or finished. */
public enum RestaurantDeliveryStatus {
    PREPARING,
    OUT,
    DELIVERED,
    RETURNED
}
