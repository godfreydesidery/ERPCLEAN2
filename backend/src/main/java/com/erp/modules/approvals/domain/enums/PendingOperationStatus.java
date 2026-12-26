package com.erp.modules.approvals.domain.enums;

/** PENDING covers both "waiting for approval" and "approved, not posted yet"; the engine knows which. */
public enum PendingOperationStatus {
    PENDING,
    POSTED,
    REJECTED,
    CANCELLED
}
