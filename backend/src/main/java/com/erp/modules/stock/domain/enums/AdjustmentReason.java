package com.erp.modules.stock.domain.enums;

/**
 * Fixed reason codes for manual ADJUSTMENT movements (ADR-0010 D-7, BR-STOCK-05).
 *
 * <p>The DB CHECK on {@code stock_movements.reason_code} enforces only
 * <em>presence-when-ADJUSTMENT</em>; this enum is the service-layer gate that validates the value
 * is within the accepted list. Add a new constant here when the owner expands the list; no schema
 * change required (D-7 deliberately avoids a DB enum-list CHECK for owner-tunability).
 */
public enum AdjustmentReason {

    /** Physical stocktake count differs from the system level. */
    COUNT_CORRECTION,

    /** Stock written off as physically damaged. */
    DAMAGE,

    /** Loss due to theft, spillage, or natural shrinkage. */
    SHRINKAGE,

    /** Stock past its expiry date; no batch/expiry tracking in v1. */
    EXPIRY,

    /** Manual fix to a mis-received quantity (alternative to a Goods Receipt reversal). */
    RECEIPT_CORRECTION,

    /**
     * Entering initial on-hand stock for a product whose opening-balance window has closed (its
     * first movement already posted) — the honest reason when Opening Balance is no longer allowed.
     */
    OPENING_STOCK,

    /** Kitchen waste and voided cooked food; charged to food waste, never typed as an adjustment. */
    WASTE,

    /** Food eaten by staff; charged to staff meals, never typed as an adjustment. */
    STAFF_MEAL,

    /** Any other reason — the free-text {@code note} should accompany this choice. */
    OTHER;

    /**
     * Whether a user may record this reason in this direction (ADR-0084 C-1). Lost, damaged and
     * expired goods leave by write-off; a serial-tracked unit cannot be written off yet, so it
     * still leaves here.
     *
     * @param mayCorrect the user holds {@code STOCK.COUNT.POST}
     */
    public boolean allowed(boolean decrease, boolean serialTracked, boolean mayCorrect) {
        return switch (this) {
            case COUNT_CORRECTION, RECEIPT_CORRECTION -> mayCorrect;
            case OPENING_STOCK -> !decrease;
            case WASTE, STAFF_MEAL -> false;
            case DAMAGE, EXPIRY, SHRINKAGE, OTHER -> mayCorrect && (!decrease || serialTracked);
        };
    }
}
