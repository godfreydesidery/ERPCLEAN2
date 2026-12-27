package com.erp.modules.stock.domain.entity;

import com.erp.modules.stock.domain.enums.StockBatchEntryKind;
import com.erp.platform.common.domain.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;

/** One change to a batch's quantity (ADR-0083). Append-only: a correction is another entry. */
@Entity
@Table(name = "stock_batch_entries")
@Getter
public class StockBatchEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "uid", nullable = false, updatable = false, length = 26)
    private String uid;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "stock_batch_id", nullable = false, updatable = false)
    private Long stockBatchId;

    @Column(name = "stock_movement_id", updatable = false)
    private Long stockMovementId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_kind", nullable = false, updatable = false, length = 10)
    private StockBatchEntryKind entryKind;

    @Column(name = "quantity", nullable = false, updatable = false, precision = 19, scale = 6)
    private BigDecimal quantity;

    @Column(name = "note", updatable = false, length = 500)
    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    protected StockBatchEntry() {
        // JPA
    }

    private StockBatchEntry(StockBatch batch, Long movementId, StockBatchEntryKind kind,
                            BigDecimal quantity, String note, Long actorId) {
        this.companyId = batch.getCompanyId();
        this.branchId = batch.getBranchId();
        this.stockBatchId = batch.getId();
        this.stockMovementId = movementId;
        this.entryKind = kind;
        this.quantity = quantity;
        this.note = note;
        this.createdBy = actorId;
    }

    public static StockBatchEntry moved(StockBatch batch, Long movementId, BigDecimal quantity,
                                        Long actorId) {
        return new StockBatchEntry(batch, movementId, StockBatchEntryKind.MOVEMENT, quantity, null,
                actorId);
    }

    public static StockBatchEntry assigned(StockBatch batch, BigDecimal quantity, String note,
                                           Long actorId) {
        return new StockBatchEntry(batch, null, StockBatchEntryKind.ASSIGN, quantity, note, actorId);
    }

    @PrePersist
    void stampCreated() {
        if (uid == null) {
            uid = Ulid.next();
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
