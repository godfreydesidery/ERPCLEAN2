package com.erp.modules.sales.domain.entity;

import com.erp.modules.sales.domain.enums.RestaurantDeliveryStatus;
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
 * Where a DELIVERY order goes, who carries it and how far it has got (ADR-0085 C-4). One per order;
 * every change is made while the order row is locked.
 */
@Getter
@Entity
@Table(name = "restaurant_deliveries")
public class RestaurantDelivery extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "restaurant_order_id", nullable = false, updatable = false)
    private Long restaurantOrderId;

    @Column(name = "phone", nullable = false, length = 30)
    private String phone;

    @Column(name = "address", nullable = false, length = 500)
    private String address;

    @Column(name = "fee_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal feeAmount = BigDecimal.ZERO;

    @Column(name = "rider_id")
    private Long riderId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 12)
    private RestaurantDeliveryStatus status = RestaurantDeliveryStatus.PREPARING;

    @Column(name = "sent_out_at")
    private Instant sentOutAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "returned_at")
    private Instant returnedAt;

    @Column(name = "return_reason", length = 255)
    private String returnReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected RestaurantDelivery() {}

    public RestaurantDelivery(RestaurantOrder order, String phone, String address,
                              BigDecimal feeAmount, Long riderId, Long createdBy) {
        this.companyId         = order.getCompanyId();
        this.branchId          = order.getBranchId();
        this.restaurantOrderId = order.getId();
        this.phone             = phone;
        this.address           = address;
        this.feeAmount         = feeAmount;
        this.riderId           = riderId;
        this.createdBy         = createdBy;
    }

    /** Corrects the details. A delivery that came back keeps its own. */
    public void change(String phone, String address, BigDecimal feeAmount, Long riderId,
                       Long by, Instant at) {
        if (status == RestaurantDeliveryStatus.RETURNED) {
            throw new IllegalStateException("This delivery came back. It can no longer be changed.");
        }
        if (riderId == null && status != RestaurantDeliveryStatus.PREPARING) {
            throw new IllegalArgumentException("Choose the rider who has this order.");
        }
        this.phone     = phone;
        this.address   = address;
        this.feeAmount = feeAmount;
        this.riderId   = riderId;
        touch(by, at);
    }

    public void sendOut(Long riderId, Long by, Instant at) {
        if (status != RestaurantDeliveryStatus.PREPARING) {
            throw new IllegalStateException("This order has already been sent out.");
        }
        if (riderId == null) {
            throw new IllegalArgumentException("Choose a rider for this delivery.");
        }
        this.riderId   = riderId;
        this.status    = RestaurantDeliveryStatus.OUT;
        this.sentOutAt = at;
        touch(by, at);
    }

    public void markDelivered(Long by, Instant at) {
        if (status != RestaurantDeliveryStatus.OUT) {
            throw new IllegalStateException(status == RestaurantDeliveryStatus.PREPARING
                    ? "Send the order out with a rider first."
                    : "This delivery is already finished.");
        }
        this.status      = RestaurantDeliveryStatus.DELIVERED;
        this.deliveredAt = at;
        touch(by, at);
    }

    /** Came back. One marked delivered by mistake can still come back. */
    public void markReturned(String reason, Long by, Instant at) {
        if (status == RestaurantDeliveryStatus.PREPARING) {
            throw new IllegalStateException("This order has not been sent out yet.");
        }
        if (status == RestaurantDeliveryStatus.RETURNED) {
            throw new IllegalStateException("This delivery is already marked as returned.");
        }
        this.status       = RestaurantDeliveryStatus.RETURNED;
        this.returnedAt   = at;
        this.returnReason = reason;
        touch(by, at);
    }

    private void touch(Long by, Instant at) {
        this.updatedBy = by;
        this.updatedAt = at;
    }
}
