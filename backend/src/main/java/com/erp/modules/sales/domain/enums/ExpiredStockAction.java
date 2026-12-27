package com.erp.modules.sales.domain.enums;

/** What happens when a sale would take expired stock (ADR-0083). */
public enum ExpiredStockAction {
    /** A manager with SALES.EXPIRED.OVERRIDE must approve it. */
    APPROVE,
    /** Never sold. */
    BLOCK
}
