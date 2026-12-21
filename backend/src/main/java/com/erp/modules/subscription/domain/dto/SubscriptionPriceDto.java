package com.erp.modules.subscription.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** One row of the price list (ADR-0075 D-1); {@code amount} excludes VAT. */
public record SubscriptionPriceDto(String itemCode, String itemName, String billingCycle,
                                   String currencyCode, BigDecimal amount, Instant updatedAt) {
}
