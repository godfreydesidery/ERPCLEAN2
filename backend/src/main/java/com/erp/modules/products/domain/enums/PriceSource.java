package com.erp.modules.products.domain.enums;

/**
 * Which pricing rule resolved the unit price for a line (ADR-0029 D-7).
 * Stored on the line as a diagnostic — never used in financial math, except
 * that the kinds the server adds to a restaurant bill ({@link #isBillExtra}) are told apart by it.
 */
public enum PriceSource {
    CUSTOMER_PRICE,
    PROMOTION,
    TIER,
    LIST_PRICE,
    /** The item's own price at the document's branch ({@code product_branch.branch_price}, ADR-0073). */
    BRANCH_PRICE,
    /** The service charge on a restaurant bill, worked out by the server (ADR-0085 A-3). */
    SERVICE_CHARGE,
    /** The delivery fee on a restaurant bill, worked out by the server (ADR-0085 C-4). */
    DELIVERY_FEE,
    NONE;

    /** A line the server added to a restaurant bill, not something the guest ordered. */
    public boolean isBillExtra() {
        return this == SERVICE_CHARGE || this == DELIVERY_FEE;
    }
}
