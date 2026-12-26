package com.erp.modules.stock.domain.enums;

/** Why stock is written off (ADR-0083 D-6). */
public enum WriteOffReason {
    EXPIRY,
    DAMAGE,
    RECALL,
    SHRINKAGE,
    /** Spoiled, burnt or cooked and not sold (ADR-0085). */
    WASTE,
    STAFF_MEAL,
    OTHER;

    /** Kitchen use: a dish is written off as the ingredients its recipe uses. */
    public boolean isKitchen() {
        return this == WASTE || this == STAFF_MEAL;
    }

    public AdjustmentReason adjustmentReason() {
        return switch (this) {
            case EXPIRY -> AdjustmentReason.EXPIRY;
            case DAMAGE -> AdjustmentReason.DAMAGE;
            case SHRINKAGE -> AdjustmentReason.SHRINKAGE;
            case WASTE -> AdjustmentReason.WASTE;
            case STAFF_MEAL -> AdjustmentReason.STAFF_MEAL;
            case RECALL, OTHER -> AdjustmentReason.OTHER;
        };
    }
}
