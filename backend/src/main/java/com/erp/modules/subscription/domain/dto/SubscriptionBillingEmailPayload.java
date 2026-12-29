package com.erp.modules.subscription.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Outbox payload of {@code SUBSCRIPTION.BILLING_EMAIL} (ADR-0089): email one invoice, or confirm
 * one payment, or remind of a one-off invoice. Carries everything the email needs, so the consumer reads no subscription table.
 *
 * @param kind         {@link #INVOICE}, {@link #PAYMENT} or {@link #REMINDER}
 * @param invoiceId    null for a payment made without an invoice
 * @param paymentId    set for a payment only
 * @param requestedBy  the operator who asked to send it again; null = automatic
 * @param billingEmail the tenant's billing address; null = its administrators
 * @param print        the invoice, or null for a payment made without one
 * @param payment      set for a payment only
 * @param reminderKey  set for a reminder only: the invoice and which reminder, so each is sent once
 */
public record SubscriptionBillingEmailPayload(
        String kind,
        Long organisationId,
        Long invoiceId,
        Long paymentId,
        Long requestedBy,
        String billingEmail,
        String sellerName,
        SubscriptionInvoicePrintDto print,
        Payment payment,
        String reminderKey) {

    public static final String INVOICE = "INVOICE";
    public static final String PAYMENT = "PAYMENT";
    public static final String REMINDER = "REMINDER";

    public record Payment(BigDecimal amount, String currencyCode, LocalDate paidOn,
                          LocalDate paidUntil, String reference) {
    }
}
