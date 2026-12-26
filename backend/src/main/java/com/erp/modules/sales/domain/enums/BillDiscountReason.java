package com.erp.modules.sales.domain.enums;

/** Why a discount was taken off a whole bill (ADR-0086). Stored in bill_discount_reason. */
public enum BillDiscountReason {
    DAMAGED,
    LOYAL_CUSTOMER,
    BULK_BUY,
    PRICE_MATCH,
    ROUNDING,
    OTHER
}
