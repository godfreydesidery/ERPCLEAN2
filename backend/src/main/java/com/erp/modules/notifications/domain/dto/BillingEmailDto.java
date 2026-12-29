package com.erp.modules.notifications.domain.dto;

import java.time.Instant;

/**
 * An invoice or payment email, for the platform console (ADR-0089).
 *
 * @param kind        INVOICE, PAYMENT or REMINDER
 * @param sentTo      the address; empty when there was nobody to send to
 * @param status      PENDING, SENT, FAILED or UNKNOWN (it may or may not have been sent)
 * @param requestedBy who asked to send it again; null = automatic
 */
public record BillingEmailDto(
        String uid,
        String kind,
        String invoiceNo,
        String sentTo,
        String status,
        String problem,
        Instant createdAt,
        String requestedBy) {
}
