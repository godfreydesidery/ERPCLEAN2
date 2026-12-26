package com.erp.modules.sales.domain.entity;

import com.erp.modules.sales.domain.enums.PrescriptionAction;
import com.erp.modules.sales.domain.enums.BelowCostAction;
import com.erp.modules.sales.domain.enums.DiscountApprovalAction;
import com.erp.modules.sales.domain.enums.ExpiredStockAction;
import com.erp.platform.common.domain.UidEntity;
import com.erp.platform.common.money.CurrencyCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/**
 * Per-company SO approval threshold configuration (deferred item D-4, extends the engine-derived
 * sales-order approval flow shipped in PR #189). One row per company. Gate disabled by default
 * (so_approval_enabled = false). Mirrors {@code PurchaseSettings}.
 */
@Getter
@Entity
@Table(name = "sales_settings")
public class SalesSettings extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    /** NULL = any SO value triggers approval (when enabled). 0 = all SOs. */
    @Column(name = "so_approval_threshold_amount", precision = 19, scale = 4)
    @Setter
    private BigDecimal soApprovalThresholdAmount;

    @Column(name = "so_approval_enabled", nullable = false)
    @Setter
    private boolean soApprovalEnabled = false;

    /**
     * Configurable "block negative stock on sale" (owner decision 2026-07-05, V87). {@code false}
     * (the default) = a sale that would drive on-hand negative is BLOCKED; {@code true} = backorder
     * is allowed. Enforced synchronously by {@code NegativeStockGuard} at every sale-issue path
     * (DIRECT/POS invoice finalise, SO delivery create) — NOT by the async stock-module consumers.
     */
    @Column(name = "allow_negative_stock", nullable = false)
    @Setter
    private boolean allowNegativeStock = false;

    /**
     * Configurable "sale at or below cost" policy (owner decision 2026-08-01, V93).
     * {@link BelowCostAction#OFF} (the default) = no check, the pre-V93 behaviour. Enforced
     * synchronously by {@code BelowCostGuard} at sales-invoice finalise (which is also the POS
     * path) against the product's moving-average cost.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "below_cost_action", nullable = false, length = 16)
    @Setter
    private BelowCostAction belowCostAction = BelowCostAction.OFF;

    /**
     * Configurable "manager-authorised discount" policy (K7, V95).
     * {@link DiscountApprovalAction#OFF} (the default) = no ceiling is enforced, the pre-K7
     * behaviour. Enforced synchronously by {@code DiscountAuthorisationGuard} on every path that can
     * put a discount on a sales-invoice line — the web invoice screen and the till alike, since a
     * POS sale is built out of add-line calls.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "discount_approval_action", nullable = false, length = 16)
    @Setter
    private DiscountApprovalAction discountApprovalAction = DiscountApprovalAction.OFF;

    /**
     * The discount a cashier may apply unaided, as a percent of the line's gross (V95,
     * {@code NUMERIC(5,2)}, DB CHECK 0–100). {@code NULL} = no ceiling configured, which
     * {@code DiscountAuthorisationGuard} reads as ZERO once the policy is on — turning the policy on
     * without naming a number means every discount needs authority. That is the safe direction to
     * fail: reading an unset ceiling as "unlimited" would make switching the policy on do nothing,
     * which is exactly how the negative-stock toggle managed to look enabled while allowing
     * everything. Ignored entirely while the action is OFF.
     */
    @Column(name = "max_discount_percent", precision = 5, scale = 2)
    @Setter
    private BigDecimal maxDiscountPercent;

    /**
     * How many hours a till session may stay open and still take sales (V113). {@code null} (the
     * default) = use the server setting {@code erp.pos.session.max-open-age}; {@code 0} = no limit;
     * otherwise 12–168 (DB CHECK). Resolved by {@code PosSessionAgePolicy}; surfaced on the API as
     * {@code PosSessionLimitMode} + hours.
     */
    @Column(name = "pos_session_max_open_hours")
    @Setter
    private Integer posSessionMaxOpenHours;

    /**
     * How many days after the sale a till may still take items back, on a later shift (V128,
     * ADR-0080). {@code null} (the default) or {@code 0} = off: items can only be returned while the
     * shift that sold them is open. Otherwise 1–365 (DB CHECK).
     */
    @Column(name = "pos_return_days")
    @Setter
    private Integer posReturnDays;

    /** Selling expired stock: a manager's approval, or never (V133, ADR-0083). */
    @Enumerated(EnumType.STRING)
    @Column(name = "expired_stock_action", nullable = false, length = 16)
    @Setter
    private ExpiredStockAction expiredStockAction = ExpiredStockAction.APPROVE;

    /** Whether a seller may pick a batch other than the one that expires first (V133). */
    @Column(name = "allow_batch_choice", nullable = false)
    @Setter
    private boolean allowBatchChoice = false;

    /** Days before expiry that a batch counts as near expiry; a product may override it (V133). */
    @Column(name = "near_expiry_days", nullable = false)
    @Setter
    private int nearExpiryDays = 90;

    /** Count the drawer by note and coin at close (V136, ADR-0084); the till asks, the server does not insist. */
    @Column(name = "pos_count_by_denomination", nullable = false)
    @Setter
    private boolean posCountByDenomination = false;

    /** A cash difference above this needs a reason at reconcile (V136). */
    @Column(name = "pos_variance_tolerance", nullable = false, precision = 19, scale = 4)
    @Setter
    private BigDecimal posVarianceTolerance = new BigDecimal("1000");

    /** May the cashier of a shift reconcile it — for a one-person shop (V136). */
    @Column(name = "pos_allow_self_reconcile", nullable = false)
    @Setter
    private boolean posAllowSelfReconcile = false;

    /** What the counter does about prescription medicines (V147, ADR-0087). */
    @Enumerated(EnumType.STRING)
    @Column(name = "prescription_action", nullable = false, length = 10)
    @Setter
    private PrescriptionAction prescriptionAction = PrescriptionAction.OFF;

    /** A second person for every controlled-medicine sale (V147). */
    @Column(name = "controlled_second_person", nullable = false)
    @Setter
    private boolean controlledSecondPerson = false;

    /** Offers, quantity prices and bill discount (V144, ADR-0086). Off until switched on. */
    @Column(name = "offers_enabled", nullable = false)
    @Setter
    private boolean offersEnabled = false;

    @Column(name = "currency", nullable = false, length = 3)
    @Setter
    private CurrencyCode currency = CurrencyCode.of("TZS");

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "updated_at")
    @Setter
    private Instant updatedAt;

    @Column(name = "updated_by")
    @Setter
    private Long updatedBy;

    protected SalesSettings() {
        // JPA
    }

    public SalesSettings(Long companyId, Long createdBy) {
        this.companyId = companyId;
        this.createdBy = createdBy;
    }
}
