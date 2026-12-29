package com.erp.modules.subscription.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Outbox payload of {@code SUBSCRIPTION.BILLING_EMAIL} (ADR-0089): email one invoice, or confirm
 * one payment. Carries everything the email needs, so the consumer reads no subscription table.
 *
 * @param kind         {@link #INVOICE} or {@link #PAYMENT}
 * @param invoiceId    null for a payment made without an invoice
 * @param paymentId    set for a payment only
 * @param requestedBy  the operator who asked to send it again; null = automatic
 * @param billingEmail the tenant's billing address; null = its administrators
 * @param print        the invoice, or null for a payment made without one
 * @param payment      set for a payment only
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
        Payment payment) {

    public static final String INVOICE = "INVOICE";
    public static final String PAYMENT = "PAYMENT";

    public record Payment(BigDecimal amount, String currencyCode, LocalDate paidOn,
                          LocalDate paidUntil, String reference) {
    }
}
