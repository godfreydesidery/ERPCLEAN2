package com.erp.modules.subscription.domain.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * A tenant's own subscription page (ADR-0075 D-3): the plan, what it includes, seats and other
 * limits in use, the dates on the ladder, invoices and payments, and every plan for comparison.
 * Read by the tenant's administrators (COMPANY.MANAGE); never another tenant's.
 */
public record MySubscriptionDto(
        String planCode,
        String planName,
        String stage,
        String billingCycle,
        LocalDate trialEndsOn,
        LocalDate paidUntil,
        LocalDate dueDate,
        LocalDate readOnlyFrom,
        LocalDate suspendedFrom,
        boolean addOnRestaurant,
        boolean addOnOrbixHq,
        boolean addOnMobilePos,
        List<TenantSubscriptionDto.CapUsage> caps,
        List<PlanCatalogueDto.ModuleDto> modules,
        List<LockedModuleDto> lockedModules,
        List<SubscriptionInvoiceDto> invoices,
        List<TenantSubscriptionDto.Payment> payments,
        boolean upgradeRequestOpen,
        PlanCatalogueDto catalogue,
        String billingEmail,
        List<PaymentMethodDto> paymentMethods,
        List<SmsBundleDto> smsBundles) {
}
