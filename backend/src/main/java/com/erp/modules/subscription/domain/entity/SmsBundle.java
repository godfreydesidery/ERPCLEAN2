package com.erp.modules.subscription.domain.entity;

import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;

/**
 * A number of SMS at a price before VAT (ADR-0090). An invoice copies both, so a change applies to
 * new invoices only.
 */
@Getter
@Entity
@Table(name = "sms_bundles")
public class SmsBundle extends UidEntity {

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    @Column(name = "messages", nullable = false)
    private int messages;

    @Column(name = "price", nullable = false, precision = 19, scale = 2)
    private BigDecimal price;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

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

    protected SmsBundle() {
        // JPA
    }

    public SmsBundle(Long createdBy) {
        this.createdBy = createdBy;
    }

    public void change(String name, int messages, BigDecimal price, String currencyCode,
                       boolean active, Long actorId) {
        this.name = name;
        this.messages = messages;
        this.price = price;
        this.currencyCode = currencyCode;
        this.active = active;
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }
}
