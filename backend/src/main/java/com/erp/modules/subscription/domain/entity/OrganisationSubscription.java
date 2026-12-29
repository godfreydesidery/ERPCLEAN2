package com.erp.modules.subscription.domain.entity;

import com.erp.modules.subscription.domain.enums.BillingCycle;
import com.erp.modules.subscription.domain.enums.PlanCode;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;

/**
 * A tenant's subscription (ADR-0069): plan, add-ons, cap overrides, and the dates that place it on
 * the non-payment ladder. One row per organisation; no row means unrestricted (D-10).
 */
@Getter
@Entity
@Table(name = "organisation_subscriptions")
public class OrganisationSubscription extends UidEntity {

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private Long organisationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "plan_code", nullable = false, length = 20)
    private PlanCode planCode;

    @Column(name = "addon_restaurant", nullable = false)
    private boolean addOnRestaurant;

    @Column(name = "addon_orbixhq", nullable = false)
    private boolean addOnOrbixHq;

    /** ADR-0074: selling from the OrbixHQ app. Meaningful only with {@link #addOnOrbixHq}. */
    @Column(name = "addon_mobile_pos", nullable = false)
    private boolean addOnMobilePos;

    @Column(name = "max_users_override")
    private Integer maxUsersOverride;

    @Column(name = "max_branches_override")
    private Integer maxBranchesOverride;

    @Column(name = "max_tills_override")
    private Integer maxTillsOverride;

    @Column(name = "max_companies_override")
    private Integer maxCompaniesOverride;

    /** ADR-0075 / V120: null = the plan's products cap. */
    @Column(name = "max_products_override")
    private Integer maxProductsOverride;

    @Enumerated(EnumType.STRING)
    @Column(name = "billing_cycle", nullable = false, length = 20)
    private BillingCycle billingCycle = BillingCycle.MONTHLY;

    @Column(name = "trial_ends_on")
    private LocalDate trialEndsOn;

    @Column(name = "paid_until")
    private LocalDate paidUntil;

    @Column(name = "grace_days", nullable = false)
    private int graceDays = 7;

    @Column(name = "read_only_days", nullable = false)
    private int readOnlyDays = 7;

    @Column(name = "notes", length = 500)
    private String notes;

    /** ADR-0075: a negotiated price per billing period, excl. VAT; null = the price list. */
    @Column(name = "contract_amount", precision = 19, scale = 2)
    private java.math.BigDecimal contractAmount;

    @Column(name = "contract_currency", length = 3)
    private String contractCurrency;

    /** ADR-0089: where invoices go; null = the tenant's administrators. */
    @Column(name = "billing_email", length = 160)
    private String billingEmail;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected OrganisationSubscription() {
        // JPA
    }

    public OrganisationSubscription(Long organisationId, PlanCode planCode, Long createdBy) {
        this.organisationId = organisationId;
        this.planCode = planCode;
        this.createdBy = createdBy;
    }

    /** Replace every operator-editable term at once (the edit form sends the whole subscription). */
    public void changeTerms(PlanCode planCode, boolean addOnRestaurant, boolean addOnOrbixHq,
                            boolean addOnMobilePos, BillingCycle billingCycle, LocalDate trialEndsOn, LocalDate paidUntil,
                            int graceDays, int readOnlyDays, Integer maxUsersOverride,
                            Integer maxBranchesOverride, Integer maxTillsOverride,
                            Integer maxCompaniesOverride, Integer maxProductsOverride,
                            String notes, Long actorId) {
        this.planCode = planCode;
        this.addOnRestaurant = addOnRestaurant;
        this.addOnOrbixHq = addOnOrbixHq;
        this.addOnMobilePos = addOnMobilePos;
        this.billingCycle = billingCycle;
        this.trialEndsOn = trialEndsOn;
        this.paidUntil = paidUntil;
        this.graceDays = graceDays;
        this.readOnlyDays = readOnlyDays;
        this.maxUsersOverride = maxUsersOverride;
        this.maxBranchesOverride = maxBranchesOverride;
        this.maxTillsOverride = maxTillsOverride;
        this.maxCompaniesOverride = maxCompaniesOverride;
        this.maxProductsOverride = maxProductsOverride;
        this.notes = notes;
        touch(actorId);
    }

    /**
     * ADR-0075: set or clear the negotiated price. Both or neither: an amount needs its currency.
     */
    public void contract(java.math.BigDecimal amount, String currency, Long actorId) {
        if ((amount == null) != (currency == null)) {
            throw new IllegalArgumentException("A contract price needs both an amount and a currency.");
        }
        if (amount != null && amount.signum() < 0) {
            throw new IllegalArgumentException("A contract price cannot be negative.");
        }
        this.contractAmount = amount;
        this.contractCurrency = currency;
        touch(actorId);
    }

    /** A new tenant's trial (D-7). */
    public void startTrial(LocalDate trialEndsOn, boolean addOnRestaurant, boolean addOnOrbixHq) {
        this.trialEndsOn = trialEndsOn;
        this.addOnRestaurant = addOnRestaurant;
        this.addOnOrbixHq = addOnOrbixHq;
    }

    /** A recorded payment moves the paid-until date (D-8). */
    public void paidUntil(LocalDate paidUntil, Long actorId) {
        this.paidUntil = paidUntil;
        touch(actorId);
    }

    public void billingEmail(String billingEmail, Long actorId) {
        this.billingEmail = billingEmail;
        touch(actorId);
    }

    private void touch(Long actorId) {
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }
}
