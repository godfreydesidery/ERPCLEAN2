package com.erp.modules.notifications.domain.enums;

/**
 * Delivery channel for a notification (ADR-0024 D-3).
 * IN_APP, EMAIL and SMS are sent; the full set is reserved in the DB CHECK so adding a
 * sender is additive (NFR-NOTIF-07).
 */
public enum NotificationChannel {
    IN_APP,
    EMAIL,
    SMS,
    /** Reserved — not sent yet. */
    WHATSAPP,
    /** Reserved — not sent in v1. */
    PUSH,
    /** Reserved — not sent in v1. */
    WEBHOOK
}
