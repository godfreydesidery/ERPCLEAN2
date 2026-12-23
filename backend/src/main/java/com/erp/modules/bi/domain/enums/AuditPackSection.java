package com.erp.modules.bi.domain.enums;

import java.util.List;

/**
 * The sections of the audit pack (G-59, PF-12), in workbook order, each with the permission codes a
 * caller must hold to receive it — the same codes its own screen is gated on, so the pack never
 * discloses a figure the caller could not already see on screen.
 */
public enum AuditPackSection {
    TRIAL_BALANCE("Trial balance", List.of("GL.VIEW")),
    JOURNAL_DAY_BOOK("Journal day book", List.of("GL.VIEW")),
    AR_RECONCILIATION("AR control reconciliation", List.of("AR.VIEW")),
    AP_RECONCILIATION("AP control reconciliation", List.of("AP.VIEW")),
    FIXED_ASSET_RECONCILIATION("Fixed asset reconciliation", List.of("FA.VIEW")),
    INVENTORY_VALUATION("Inventory valuation vs GL", List.of("INVENTORY.VALUATION.VIEW")),
    PAYROLL_RECONCILIATION("Payroll to GL reconciliation", List.of("HR.PAYROLL.VIEW", "GL.VIEW")),
    POSTING_EXCEPTIONS("Posting exceptions", List.of("GL.VIEW"));

    private final String title;
    private final List<String> requiredPermissions;

    AuditPackSection(String title, List<String> requiredPermissions) {
        this.title = title;
        this.requiredPermissions = requiredPermissions;
    }

    public String title() {
        return title;
    }

    /** Every one of these codes is required (a conjunction). */
    public List<String> requiredPermissions() {
        return requiredPermissions;
    }
}
