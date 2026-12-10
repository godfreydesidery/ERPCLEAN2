package com.erp.modules.subscription.domain.enums;

/** A subscription invoice's state (ADR-0075). Only an OPEN invoice can be paid or voided. */
public enum InvoiceStatus {
    OPEN,
    PAID,
    VOID
}
