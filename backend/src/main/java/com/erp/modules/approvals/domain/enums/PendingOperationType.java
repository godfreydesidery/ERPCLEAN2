package com.erp.modules.approvals.domain.enums;

/** What can wait for a second person (ADR-0084 B-1). The name is also the approval policy's document type. */
public enum PendingOperationType {
    SUPPLIER_PAYMENT,
    PAYMENT_RUN,
    MANUAL_JOURNAL;

    public static boolean isOne(String documentType) {
        for (PendingOperationType t : values()) {
            if (t.name().equals(documentType)) {
                return true;
            }
        }
        return false;
    }
}
