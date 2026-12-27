package com.erp.modules.sales.domain.enums;

/** What happened to a booking's deposit (ADR-0085 C-2). Each event is a new row. */
public enum RestaurantDepositEntryType {
    TAKEN,
    USED,
    REFUNDED,
    KEPT
}
