package com.erp.modules.subscription.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * A subscription invoice (ADR-0075 D-2), for the platform console and the tenant's own page.
 * Amounts are numbers; {@code vatRate} is a percentage (18.00).
 */
public record SubscriptionInvoiceDto(
        String uid,
        String invoiceNo,
        String organisationUid,
        String organisationName,
        String planCode,
        String planName,
        String billingCycle,
        LocalDate periodStart,
        LocalDate periodEnd,
        LocalDate issuedOn,
        LocalDate dueOn,
        String currencyCode,
        BigDecimal subtotal,
        BigDecimal vatRate,
        BigDecimal vatAmount,
        BigDecimal total,
        String status,
        LocalDate paidOn,
        String voidReason,
        Party seller,
        Party buyer,
        List<Line> lines) {

    public record Party(String name, String tin, String vrn) {
    }

    public record Line(int lineNo, String itemCode, String description, BigDecimal amount) {
    }
}
