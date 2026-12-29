package com.erp.modules.subscription.domain.dto;

/**
 * Outbox payload of {@code SUBSCRIPTION.SMS_CREDIT} (ADR-0090): a paid SMS invoice adds its
 * messages to the tenant's balance, and cancelling that payment takes them back.
 *
 * @param messages above zero for a payment, below zero for a cancelled one
 * @param actorId  who recorded or cancelled the payment
 */
public record SmsCreditPayload(Long organisationId, Long paymentId, int messages, Long actorId) {
}
