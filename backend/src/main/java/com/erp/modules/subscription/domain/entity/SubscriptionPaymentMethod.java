package com.erp.modules.subscription.domain.entity;

import com.erp.modules.subscription.domain.enums.PaymentMethodKind;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

/**
 * A bank account or mobile money number that tenants pay the platform into (ADR-0089). It is not
 * copied onto invoices: an unpaid invoice always shows the current details, so nobody pays into an
 * account that has been closed.
 */
@Getter
@Entity
@Table(name = "subscription_payment_methods")
public class SubscriptionPaymentMethod extends UidEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 20)
    private PaymentMethodKind kind;

    @Column(name = "provider_name", nullable = false, length = 120)
    private String providerName;

    @Column(name = "account_name", nullable = false, length = 120)
    private String accountName;

    @Column(name = "account_no", nullable = false, length = 60)
    private String accountNo;

    @Column(name = "bank_branch", length = 120)
    private String bankBranch;

    @Column(name = "swift_bic", length = 11)
    private String swiftBic;

    /** Null = any currency. */
    @Column(name = "currency_code", length = 3)
    private String currencyCode;

    @Column(name = "instructions", length = 300)
    private String instructions;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected SubscriptionPaymentMethod() {
        // JPA
    }

    public SubscriptionPaymentMethod(Long createdBy) {
        this.createdBy = createdBy;
    }

    /** Replaces every detail at once. Branch and SWIFT code belong to a bank account only. */
    public void change(PaymentMethodKind kind, String providerName, String accountName,
                       String accountNo, String bankBranch, String swiftBic, String currencyCode,
                       String instructions, int sortOrder, boolean active, Long actorId) {
        boolean bank = kind == PaymentMethodKind.BANK;
        this.kind = kind;
        this.providerName = providerName;
        this.accountName = accountName;
        this.accountNo = accountNo;
        this.bankBranch = bank ? bankBranch : null;
        this.swiftBic = bank ? swiftBic : null;
        this.currencyCode = currencyCode;
        this.instructions = instructions;
        this.sortOrder = sortOrder;
        this.active = active;
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }
}
