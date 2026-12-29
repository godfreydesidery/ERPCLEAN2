package com.erp.modules.subscription.domain.enums;

/**
 * A subscription invoice buys a period of a plan; a one-off invoice has the operator's own lines; an
 * SMS invoice buys prepaid messages.
 */
public enum InvoiceKind {
    SUBSCRIPTION,
    ONE_OFF,
    SMS
}
