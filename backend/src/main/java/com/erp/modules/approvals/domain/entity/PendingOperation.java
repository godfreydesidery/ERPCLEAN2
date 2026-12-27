package com.erp.modules.approvals.domain.entity;

import com.erp.modules.approvals.domain.enums.PendingOperationStatus;
import com.erp.modules.approvals.domain.enums.PendingOperationType;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A payment or journal as it was entered, posted only once approved (ADR-0084 B-1, V137). */
@Getter
@Entity
@Table(name = "pending_operations")
public class PendingOperation extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 60, updatable = false)
    private PendingOperationType documentType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "jsonb", updatable = false)
    private String payload;

    @Column(name = "summary", nullable = false, length = 500, updatable = false)
    private String summary;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3, updatable = false)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private PendingOperationStatus status = PendingOperationStatus.PENDING;

    @Column(name = "posted_uid", length = 26)
    private String postedUid;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "posted_by")
    private Long postedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", nullable = false, updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected PendingOperation() {
        // JPA
    }

    public PendingOperation(Long companyId, Long branchId, PendingOperationType documentType,
                            String payload, String summary, BigDecimal amount, String currency,
                            Long createdBy) {
        this.companyId    = companyId;
        this.branchId     = branchId;
        this.documentType = documentType;
        this.payload      = payload;
        this.summary      = summary;
        this.amount       = amount;
        this.currency     = currency;
        this.createdBy    = createdBy;
    }

    public void markPosted(String documentUid, Long actorId) {
        status    = PendingOperationStatus.POSTED;
        postedUid = documentUid;
        postedAt  = Instant.now();
        postedBy  = actorId;
        touch(actorId);
    }

    /** Closes it unposted: REJECTED or CANCELLED. */
    public void close(PendingOperationStatus outcome, Long actorId) {
        status = outcome;
        touch(actorId);
    }

    private void touch(Long actorId) {
        updatedAt = Instant.now();
        updatedBy = actorId;
    }
}
