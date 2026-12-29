package com.erp.modules.subscription.domain.dto;

import java.util.List;

/**
 * An invoice with what its printed form also needs (ADR-0089).
 *
 * @param sellerCompanyId the platform's company, for its logo and address; may be null
 * @param paymentMethods  how to pay it, in its own currency; empty once it is paid
 */
public record SubscriptionInvoicePrintDto(
        SubscriptionInvoiceDto invoice,
        Long sellerCompanyId,
        List<PaymentMethodDto> paymentMethods) {
}
