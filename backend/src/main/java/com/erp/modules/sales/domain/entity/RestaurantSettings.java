package com.erp.modules.sales.domain.entity;

import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/** A branch's service charge and delivery fee (ADR-0085 A-2). No row means everything is off. */
@Getter
@Setter
@Entity
@Table(name = "restaurant_settings")
public class RestaurantSettings extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    @Setter(lombok.AccessLevel.NONE)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    @Setter(lombok.AccessLevel.NONE)
    private Long branchId;

    @Column(name = "service_charge_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal serviceChargePercent = BigDecimal.ZERO;

    @Column(name = "service_charge_dine_in", nullable = false)
    private boolean serviceChargeDineIn = true;

    @Column(name = "service_charge_takeaway", nullable = false)
    private boolean serviceChargeTakeaway = false;

    @Column(name = "service_charge_product_id")
    private Long serviceChargeProductId;

    /** The usual fee; a delivery order may name another. */
    @Column(name = "delivery_fee_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal deliveryFeeAmount = BigDecimal.ZERO;

    @Column(name = "delivery_fee_product_id")
    private Long deliveryFeeProductId;

    /** Minutes after sending when a PAID order leaves the kitchen screen; null = the usual time (V154). */
    @Column(name = "kitchen_paid_clear_minutes")
    private Integer kitchenPaidClearMinutes;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Setter(lombok.AccessLevel.NONE)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    @Setter(lombok.AccessLevel.NONE)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected RestaurantSettings() {}

    public RestaurantSettings(Long companyId, Long branchId, Long createdBy) {
        this.companyId = companyId;
        this.branchId  = branchId;
        this.createdBy = createdBy;
    }
}
