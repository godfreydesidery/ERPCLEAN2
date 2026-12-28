package com.erp.modules.notifications.service;

import java.util.Set;

/**
 * The alerts that are emailed as they happen. The others (low stock, overdue invoices, near expiry)
 * can come in hundreds, one per item, so they stay in the app until they are sent as one daily
 * summary.
 */
final class EmailAlerts {

    private static final Set<String> SENT_AT_ONCE = Set.of("APPROVAL_PENDING");

    private EmailAlerts() {
    }

    static boolean sentAtOnce(String typeKey) {
        return SENT_AT_ONCE.contains(typeKey);
    }
}
