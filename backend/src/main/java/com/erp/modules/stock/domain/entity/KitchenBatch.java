package com.erp.modules.stock.domain.entity;

import com.erp.modules.stock.domain.enums.KitchenBatchStatus;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;

/**
 * A batch of something made in the kitchen before it is sold or used, such as a sauce or dough
 * (ADR-0085 B-4). Its cost is what went in, so making it moves value between items and changes the
 * total stock value by nothing.
 */
@Getter
@Entity
@Table(name = "kitchen_batches")
public class KitchenBatch extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "location_id", nullable = false, updatable = false)
    private Long locationId;

    @Column(name = "batch_number", nullable = false, updatable = false, length = 30)
    private String number;

    @Column(name = "product_id", nullable = false, updatable = false)
    private Long productId;

    @Column(name = "quantity", nullable = false, updatable = false, precision = 19, scale = 6)
    private BigDecimal quantity;

    @Column(name = "unit_cost_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitCost = BigDecimal.ZERO;

    @Column(name = "total_cost_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalCost = BigDecimal.ZERO;

    @Column(name = "lot_number", updatable = false, length = 60)
    private String lotNumber;

    @Column(name = "expiry_date", updatable = false)
    private LocalDate expiryDate;

    @Column(name = "note", updatable = false, length = 255)
    private String note;

    @Column(name = "movement_uid", length = 26)
    private String movementUid;

    @Column(name = "idempotency_key", updatable = false, length = 64)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private KitchenBatchStatus status = KitchenBatchStatus.POSTED;

    @Column(name = "reversed_at")
    private Instant reversedAt;

    @Column(name = "reversed_by")
    private Long reversedBy;

    @Column(name = "reverse_reason", length = 255)
    private String reverseReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "kitchen_batch_id", nullable = false, updatable = false)
    @OrderBy("lineNo")
    private List<KitchenBatchLine> lines = new ArrayList<>();

    protected KitchenBatch() {
        // JPA
    }

    public KitchenBatch(Long companyId, Long branchId, Long locationId, String number,
                        Long productId, BigDecimal quantity, String lotNumber, LocalDate expiryDate,
                        String note, String idempotencyKey, Long createdBy) {
        this.companyId = companyId;
        this.branchId = branchId;
        this.locationId = locationId;
        this.number = number;
        this.productId = productId;
        this.quantity = quantity;
        this.lotNumber = lotNumber;
        this.expiryDate = expiryDate;
        this.note = note;
        this.idempotencyKey = idempotencyKey;
        this.createdBy = createdBy;
    }

    public void addLine(KitchenBatchLine line) {
        lines.add(line);
    }

    /** The batch costs what went in. */
    public void received(String movementUid, BigDecimal totalCost) {
        this.movementUid = movementUid;
        this.totalCost = totalCost;
        this.unitCost = totalCost.divide(quantity, 4, RoundingMode.HALF_UP);
    }

    public void reverse(Long actorId, String reason) {
        if (status != KitchenBatchStatus.POSTED) {
            throw new IllegalStateException("This batch has already been reversed.");
        }
        status = KitchenBatchStatus.REVERSED;
        reversedAt = Instant.now();
        reversedBy = actorId;
        reverseReason = reason;
        updatedAt = reversedAt;
        updatedBy = actorId;
    }
}
