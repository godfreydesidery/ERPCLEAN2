package com.erp.modules.stock.domain.enums;

/** Why stock is written off (ADR-0083 D-6). */
public enum WriteOffReason {
    EXPIRY,
    DAMAGE,
    RECALL,
    SHRINKAGE,
    OTHER;

    public AdjustmentReason adjustmentReason() {
        return switch (this) {
            case EXPIRY -> AdjustmentReason.EXPIRY;
            case DAMAGE -> AdjustmentReason.DAMAGE;
            case SHRINKAGE -> AdjustmentReason.SHRINKAGE;
            case RECALL, OTHER -> AdjustmentReason.OTHER;
        };
    }
}
