package com.erp.modules.subscription.domain.enums;

/**
 * How often a tenant is billed. Since ADR-0075 it also sets the length of an invoiced period;
 * {@link #CUSTOM} has no fixed length, so its invoices are issued by hand with an explicit end date.
 */
public enum BillingCycle {
    MONTHLY(1),
    QUARTERLY(3),
    HALF_YEARLY(6),
    ANNUAL(12),
    CUSTOM(0);

    private final int months;

    BillingCycle(int months) {
        this.months = months;
    }

    /** Months in one period; 0 for {@link #CUSTOM}. */
    public int months() {
        return months;
    }

    /** Whether the price list has a price for this cycle (CUSTOM has none). */
    public boolean listed() {
        return this != CUSTOM;
    }
}
