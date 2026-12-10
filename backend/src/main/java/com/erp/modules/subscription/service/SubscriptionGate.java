package com.erp.modules.subscription.service;

import com.erp.modules.subscription.domain.enums.AddOn;
import com.erp.modules.subscription.domain.enums.CapResource;
import com.erp.modules.subscription.domain.enums.SubscriptionStage;
import java.time.Instant;
import java.util.Optional;

/**
 * The runtime face of a tenant's subscription (ADR-0069): what the permission resolver, the
 * request guard, sign-in and the cap checks ask. Answers are cached per organisation and evicted
 * when the subscription changes. An organisation with no subscription (every tenant before a plan
 * is assigned, and the platform organisation) is unrestricted.
 */
public interface SubscriptionGate {

    /** The tenant's entitlement, or empty when it has no subscription (unrestricted). */
    Optional<Entitlement> entitlementOf(Long organisationId);

    /** Today's stage; {@link SubscriptionStage#UNRESTRICTED} when there is no subscription. */
    SubscriptionStage stageOf(Long organisationId);

    /** Whether the tenant's plan includes the module a permission code belongs to. */
    boolean permits(Long organisationId, String permissionCode);

    /**
     * The instant the tenant became read-only (start of the first read-only day in its time zone),
     * or {@code null} when it is not read-only or suspended today.
     */
    Instant readOnlySince(Long organisationId);

    /**
     * Refuse adding one more {@code resource} when the tenant is at its cap (D-5). Counts what is
     * already there; never removes anything. No-op without a subscription or for an unlimited cap.
     */
    void assertCanAdd(Long organisationId, CapResource resource);

    /** {@link #assertCanAdd} for the tenant that owns {@code companyId}. */
    void assertCanAddInCompany(Long companyId, CapResource resource);

    /**
     * The same test as {@link #assertCanAddInCompany}, answered instead of thrown (ADR-0074 D-5:
     * a read that reports "till limit reached" must not mark its transaction rollback-only).
     */
    boolean canAddInCompany(Long companyId, CapResource resource);

    /**
     * Whether the tenant that owns {@code companyId} has {@code addOn} (ADR-0074). True for a tenant
     * without a subscription, which is never gated (ADR-0069 D-4).
     */
    boolean hasAddOnInCompany(Long companyId, AddOn addOn);

    /** {@link #stageOf} for the tenant that owns {@code companyId}. */
    SubscriptionStage stageOfCompany(Long companyId);

    /**
     * How many of {@code resource} the tenant has now, as a cap counts them. USERS counts seats:
     * users whose roles go beyond the waiter bundle (ADR-0075 D-4).
     */
    long inUse(Long organisationId, CapResource resource);

    /**
     * Start a seat check around a change that may make users take seats - a role grant, a role's
     * permissions changing, a user re-enabled (ADR-0075 D-4). Locks the tenant's subscription row
     * and returns the seats in use now, or {@code null} when no user cap applies (no plan, or an
     * unlimited one). Pass the answer to {@link #assertSeatsAfter} once the change is written.
     */
    Long seatsBefore(Long organisationId);

    /**
     * Refuse the change (the caller's transaction rolls back) when it raised the seats in use above
     * the cap. A change that does not add a seat is always allowed, even over the cap - a tenant
     * that downgraded keeps working (ADR-0069 D-5). No-op when {@code before} is null.
     */
    void assertSeatsAfter(Long organisationId, Long before);

    /** The tenant's own time zone (its organisation's default), for "today" on the ladder. */
    java.time.ZoneId zoneOf(Long organisationId);

    /** Drop the cached answer for one tenant (called when its subscription changes). */
    void evict(Long organisationId);
}
