package com.erp.modules.sales.domain.enums;

/** Was a voided item already cooked (ADR-0085 B-2)? Made food is waste; the rest moves nothing. */
public enum RestaurantVoidOutcome {
    MADE,
    NOT_MADE
}
