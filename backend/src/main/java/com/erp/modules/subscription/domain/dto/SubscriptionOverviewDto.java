package com.erp.modules.subscription.domain.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * The platform's billing at a glance (ADR-0075 D-7). Money is per currency - amounts in different
 * currencies are never added together. {@code monthlyRecurringRevenue} counts paying tenants (active,
 * grace and read-only), excluding VAT; {@code outstanding} is the open invoices, including VAT.
 */
public record SubscriptionOverviewDto(
        List<Money> monthlyRecurringRevenue,
        List<Money> outstanding,
        Map<String, Long> tenantsByStage,
        long openUpgradeRequests,
        long tenantsWithoutPrice) {

    public record Money(String currencyCode, BigDecimal amount) {
    }
}
