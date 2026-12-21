package com.erp.modules.subscription.domain.enums;

/**
 * What a subscription invoice charges for (ADR-0075): a plan, or an add-on. One price-list row per
 * item and billing cycle ({@code subscription_prices}).
 */
public enum BillableItem {
    BASIC("Basic plan"),
    STANDARD("Standard plan"),
    PREMIUM("Premium plan"),
    ENTERPRISE("Enterprise plan"),
    RESTAURANT("Restaurant add-on"),
    ORBIXHQ("OrbixHQ app add-on"),
    MOBILE_POS("Mobile POS add-on");

    private final String displayName;

    BillableItem(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static BillableItem of(PlanCode plan) {
        return valueOf(plan.name());
    }

    public static BillableItem of(AddOn addOn) {
        return valueOf(addOn.name());
    }
}
