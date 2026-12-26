package com.erp.modules.stock.domain.entity;

import com.erp.modules.stock.domain.enums.ClaimStatus;
import com.erp.modules.stock.domain.enums.WriteOffReason;
import com.erp.modules.stock.domain.enums.WriteOffStatus;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** A stock write-off: draft, submitted, then posted or rejected by another person (ADR-0083 D-6). */
@Entity
@Table(name = "stock_write_offs")
public class StockWriteOff extends UidEntity {

    private static final int NOTE_MAX = 500;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false)
    private Long branchId;

    @Column(name = "location_id", nullable = false)
    private Long locationId;

    @Column(name = "write_off_number", nullable = false, updatable = false, length = 40)
    private String number;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason_code", nullable = false, length = 20)
    private WriteOffReason reason;

    @Column(name = "note", length = 500)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 12)
    private WriteOffStatus status = WriteOffStatus.DRAFT;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "submitted_by")
    private Long submittedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decided_by")
    private Long decidedBy;

    @Column(name = "decision_note", length = 500)
    private String decisionNote;

    @Column(name = "claim_supplier_id")
    private Long claimSupplierId;

    @Enumerated(EnumType.STRING)
    @Column(name = "claim_status", nullable = false, length = 10)
    private ClaimStatus claimStatus = ClaimStatus.NONE;

    @Column(name = "claim_reference", length = 60)
    private String claimReference;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "stock_write_off_id", nullable = false, updatable = false)
    @OrderBy("lineNo")
    private List<StockWriteOffLine> lines = new ArrayList<>();

    protected StockWriteOff() {
        // JPA
    }

    public StockWriteOff(Long companyId, Long branchId, Long locationId, String number,
                         WriteOffReason reason, String note, Long createdBy) {
        this.companyId = companyId;
        this.branchId = branchId;
        this.locationId = locationId;
        this.number = number;
        this.reason = reason;
        this.note = note;
        this.createdBy = createdBy;
    }

    @PrePersist
    void prePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    /** Changes a draft's header and drops its lines; the caller flushes before adding new ones. */
    public void redraft(Long branchId, Long locationId, WriteOffReason reason, String note,
                        Long actorId) {
        requireStatus(WriteOffStatus.DRAFT, "Only a draft write-off can be changed.");
        this.branchId = branchId;
        this.locationId = locationId;
        this.reason = reason;
        this.note = note;
        this.lines.clear();
        touch(actorId);
    }

    /**
     * Names the dishes whose ingredients the lines hold, so whoever approves sees what was cooked
     * (ADR-0085 B-1). Shortened to fit; the lines are what is written off.
     */
    public void nameDishes(String dishes) {
        requireStatus(WriteOffStatus.DRAFT, "Only a draft write-off can be changed.");
        String text = note == null ? dishes : note + " (" + dishes + ")";
        note = text.length() > NOTE_MAX ? text.substring(0, NOTE_MAX) : text;
    }

    public void addLine(StockWriteOffLine line) {
        requireStatus(WriteOffStatus.DRAFT, "Only a draft write-off can be changed.");
        lines.add(line);
    }

    public void submit(Long actorId) {
        requireStatus(WriteOffStatus.DRAFT, "Only a draft write-off can be submitted.");
        status = WriteOffStatus.SUBMITTED;
        submittedAt = Instant.now();
        submittedBy = actorId;
        touch(actorId);
    }

    public void cancel(Long actorId) {
        if (status != WriteOffStatus.DRAFT && status != WriteOffStatus.SUBMITTED) {
            throw new IllegalStateException("This write-off can no longer be cancelled.");
        }
        status = WriteOffStatus.CANCELLED;
        touch(actorId);
    }

    /** Refused unless the write-off is waiting and {@code actorId} is not who submitted it. */
    public void assertMayDecide(Long actorId) {
        requireStatus(WriteOffStatus.SUBMITTED, "This write-off is not waiting for approval.");
        if (actorId == null || Objects.equals(actorId, submittedBy)) {
            throw new ForbiddenException(
                    "Someone else must approve or reject a write-off you submitted.");
        }
    }

    public void markPosted(Long actorId, String decisionNote) {
        decide(WriteOffStatus.POSTED, actorId, decisionNote);
    }

    public void reject(Long actorId, String decisionNote) {
        decide(WriteOffStatus.REJECTED, actorId, decisionNote);
    }

    private void decide(WriteOffStatus outcome, Long actorId, String decisionNote) {
        assertMayDecide(actorId);
        this.status = outcome;
        this.decidedAt = Instant.now();
        this.decidedBy = actorId;
        this.decisionNote = decisionNote;
        touch(actorId);
    }

    /** {@code NONE} removes the claim; any other status needs the supplier. */
    public void claim(Long supplierId, ClaimStatus claimStatus, String reference, Long actorId) {
        requireStatus(WriteOffStatus.POSTED,
                "A supplier claim can be recorded only on a posted write-off.");
        boolean none = claimStatus == ClaimStatus.NONE;
        if (!none && supplierId == null) {
            throw new IllegalArgumentException("Choose the supplier you are claiming from.");
        }
        this.claimStatus = claimStatus;
        this.claimSupplierId = none ? null : supplierId;
        this.claimReference = none ? null : reference;
        touch(actorId);
    }

    private void requireStatus(WriteOffStatus required, String message) {
        if (status != required) {
            throw new IllegalStateException(message);
        }
    }

    private void touch(Long actorId) {
        updatedAt = Instant.now();
        updatedBy = actorId;
    }

    public Long getCompanyId() { return companyId; }
    public Long getBranchId() { return branchId; }
    public Long getLocationId() { return locationId; }
    public String getNumber() { return number; }
    public WriteOffReason getReason() { return reason; }
    public String getNote() { return note; }
    public WriteOffStatus getStatus() { return status; }
    public Long getSubmittedBy() { return submittedBy; }
    public Long getDecidedBy() { return decidedBy; }
    public ClaimStatus getClaimStatus() { return claimStatus; }
    public Long getClaimSupplierId() { return claimSupplierId; }
    public String getClaimReference() { return claimReference; }
    public List<StockWriteOffLine> getLines() { return Collections.unmodifiableList(lines); }
}
