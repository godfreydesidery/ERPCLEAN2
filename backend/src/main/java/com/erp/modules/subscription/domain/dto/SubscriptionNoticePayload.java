package com.erp.modules.subscription.domain.dto;

import java.time.LocalDate;

/**
 * Outbox payload of {@code SUBSCRIPTION.NOTICE} (ADR-0075 D-5): one reminder to a tenant's
 * administrators. {@code noticeKey} is unique per tenant, kind and due date, so a notice published
 * again on a later run is raised only once.
 *
 * @param kind DUE (7, 3 or 1 days before), OVERDUE, READ_ONLY or SUSPENDED
 */
public record SubscriptionNoticePayload(
        String noticeKey,
        String kind,
        String planName,
        LocalDate dueDate,
        LocalDate readOnlyFrom,
        LocalDate suspendedFrom,
        String invoiceNo,
        String invoiceAmount) {

    public static final String DUE = "DUE";
    public static final String OVERDUE = "OVERDUE";
    public static final String READ_ONLY = "READ_ONLY";
    public static final String SUSPENDED = "SUSPENDED";
}
