package com.erp.modules.subscription.domain.entity;

import com.erp.modules.subscription.domain.enums.BillableItem;
import com.erp.modules.subscription.domain.enums.BillingCycle;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;

/**
 * One line of the operator's price list (ADR-0075 D-1): the price of a plan or add-on for one
 * billing cycle, excluding VAT. Editing it changes only invoices issued afterwards; an issued
 * invoice keeps the amounts it was issued with.
 */
@Getter
@Entity
@Table(name = "subscription_prices")
public class SubscriptionPrice extends UidEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "item_code", nullable = false, updatable = false, length = 20)
    private BillableItem item;

    @Enumerated(EnumType.STRING)
    @Column(name = "billing_cycle", nullable = false, updatable = false, length = 20)
    private BillingCycle billingCycle;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected SubscriptionPrice() {
        // JPA
    }

    public SubscriptionPrice(BillableItem item, BillingCycle billingCycle, String currencyCode,
                             BigDecimal amount, Long createdBy) {
        if (!billingCycle.listed()) {
            throw new IllegalArgumentException("A custom billing cycle has no list price.");
        }
        this.item = item;
        this.billingCycle = billingCycle;
        this.currencyCode = currencyCode;
        this.amount = amount;
        this.createdBy = createdBy;
    }

    public void reprice(String currencyCode, BigDecimal amount, Long actorId) {
        this.currencyCode = currencyCode;
        this.amount = amount;
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }
}
