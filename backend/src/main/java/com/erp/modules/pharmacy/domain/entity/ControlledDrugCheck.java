package com.erp.modules.pharmacy.domain.entity;

import com.erp.platform.common.domain.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

/** A shelf count against the register by two people. Append-only; it changes no stock. */
@Entity
@Table(name = "controlled_drug_checks")
@Getter
public class ControlledDrugCheck {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "uid", nullable = false, updatable = false, length = 26)
    private String uid;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "location_id", nullable = false, updatable = false)
    private Long locationId;

    @Column(name = "product_id", nullable = false, updatable = false)
    private Long productId;

    /** Null = the stock with no batch. */
    @Column(name = "lot_number", updatable = false, length = 60)
    private String lotNumber;

    @Column(name = "book_qty", nullable = false, updatable = false, precision = 19, scale = 6)
    private BigDecimal bookQty;

    @Column(name = "counted_qty", nullable = false, updatable = false, precision = 19, scale = 6)
    private BigDecimal countedQty;

    @Column(name = "note", updatable = false, length = 500)
    private String note;

    @Column(name = "counted_by", nullable = false, updatable = false)
    private Long countedBy;

    @Column(name = "witnessed_by", updatable = false)
    private Long witnessedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    protected ControlledDrugCheck() {
        // JPA
    }

    @Builder
    private ControlledDrugCheck(Long companyId, Long branchId, Long locationId, Long productId,
                                String lotNumber, BigDecimal bookQty, BigDecimal countedQty,
                                String note, Long countedBy, Long witnessedBy) {
        this.companyId = companyId;
        this.branchId = branchId;
        this.locationId = locationId;
        this.productId = productId;
        this.lotNumber = lotNumber;
        this.bookQty = bookQty;
        this.countedQty = countedQty;
        this.note = note;
        this.countedBy = countedBy;
        this.witnessedBy = witnessedBy;
        this.createdBy = countedBy;
    }

    @PrePersist
    void stamp() {
        if (uid == null) {
            uid = Ulid.next();
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
