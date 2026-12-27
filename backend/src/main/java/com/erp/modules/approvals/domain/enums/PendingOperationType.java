package com.erp.modules.approvals.domain.enums;

/** What can wait for a second person (ADR-0084 B-1). */
public enum PendingOperationType {
    SUPPLIER_PAYMENT,
    PAYMENT_RUN,
    MANUAL_JOURNAL;

    /**
     * The document type an approval policy names. One policy covers both ways of paying a supplier,
     * so a company cannot protect one and leave the other open.
     */
    public String policyType() {
        return this == PAYMENT_RUN ? SUPPLIER_PAYMENT.name() : name();
    }

    public static boolean isOne(String documentType) {
        for (PendingOperationType t : values()) {
            if (t.name().equals(documentType)) {
                return true;
            }
        }
        return false;
    }
}
