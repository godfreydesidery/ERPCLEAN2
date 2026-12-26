package com.erp.modules.sales.domain.enums;

/** Where a table booking stands (ADR-0085 C-1). Only a BOOKED one can still be changed. */
public enum RestaurantReservationStatus {
    BOOKED,
    /** The guests arrived; the booking names the order opened for them. */
    SEATED,
    CANCELLED,
    NO_SHOW
}
