package com.erp.modules.subscription.domain.dto;

import com.erp.modules.subscription.domain.enums.BillingCycle;
import com.erp.modules.subscription.domain.enums.PlanCode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Assign or change a tenant's subscription (ADR-0069). The whole subscription is sent: a null
 * override means "the plan's cap", a null date means "none".
 */
public record UpdateTenantSubscriptionRequest(
        @NotNull PlanCode planCode,
        boolean addOnRestaurant,
        boolean addOnOrbixHq,
        /**
         * ADR-0074. Only together with {@code addOnOrbixHq}; {@code true} without it is refused.
         * {@code null} (absent — an older client) keeps the current setting: Mobile POS goes off
         * only when it is sent as {@code false}, or when OrbixHQ is turned off (owner, 2026-12-09).
         */
        Boolean addOnMobilePos,
        @NotNull BillingCycle billingCycle,
        LocalDate trialEndsOn,
        LocalDate paidUntil,
        @Min(0) @Max(365) int graceDays,
        @Min(0) @Max(365) int readOnlyDays,
        @Min(0) Integer maxUsersOverride,
        @Min(0) Integer maxBranchesOverride,
        @Min(0) Integer maxTillsOverride,
        @Min(0) Integer maxCompaniesOverride,
        @Size(max = 500) String notes,
        /** ADR-0075: a negotiated price per period, excl. VAT; null (both) = the price list. */
        @jakarta.validation.constraints.DecimalMin("0.00")
        @jakarta.validation.constraints.Digits(integer = 17, fraction = 2)
        java.math.BigDecimal contractAmount,
        @jakarta.validation.constraints.Pattern(regexp = "[A-Za-z]{3}") String contractCurrency,
        /** ADR-0075: null = the plan's products cap. */
        @Min(0) Integer maxProductsOverride) {
}
