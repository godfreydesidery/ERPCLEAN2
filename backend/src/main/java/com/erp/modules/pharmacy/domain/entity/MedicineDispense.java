package com.erp.modules.pharmacy.domain.entity;

import com.erp.modules.pharmacy.domain.enums.DispenseKind;
import com.erp.modules.pharmacy.domain.enums.MedicineClass;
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
import lombok.Builder;
import lombok.Getter;

/** What was supplied against a sale line. Append-only: a void or return adds a REVERSAL row. */
@Entity
@Table(name = "medicine_dispenses")
@Getter
public class MedicineDispense {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "uid", nullable = false, updatable = false, length = 26)
    private String uid;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_kind", nullable = false, updatable = false, length = 10)
    private DispenseKind entryKind;

    @Column(name = "reverses_id", updatable = false)
    private Long reversesId;

    /** The invoice, or the return that reversed it. */
    @Column(name = "source_uid", nullable = false, updatable = false, length = 26)
    private String sourceUid;

    @Column(name = "sales_invoice_line_id", nullable = false, updatable = false)
    private Long salesInvoiceLineId;

    @Column(name = "product_id", nullable = false, updatable = false)
    private Long productId;

    @Enumerated(EnumType.STRING)
    @Column(name = "medicine_class", nullable = false, updatable = false, length = 12)
    private MedicineClass medicineClass;

    @Column(name = "qty_in_base", nullable = false, updatable = false, precision = 19, scale = 6)
    private BigDecimal qtyInBase;

    @Column(name = "prescription_line_id", updatable = false)
    private Long prescriptionLineId;

    @Column(name = "no_rx_reason", updatable = false, length = 255)
    private String noRxReason;

    @Column(name = "authorised_by", updatable = false)
    private Long authorisedBy;

    @Column(name = "witnessed_by", updatable = false)
    private Long witnessedBy;

    @Column(name = "collected_by_name", updatable = false, length = 200)
    private String collectedByName;

    @Column(name = "collected_by_id_no", updatable = false, length = 60)
    private String collectedByIdNo;

    @Column(name = "dispensed_at", nullable = false, updatable = false)
    private Instant dispensedAt;

    @Column(name = "dispensed_by", updatable = false)
    private Long dispensedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    protected MedicineDispense() {
        // JPA
    }

    @Builder
    private MedicineDispense(Long companyId, Long branchId, String sourceUid,
                             Long salesInvoiceLineId, Long productId, MedicineClass medicineClass,
                             BigDecimal qtyInBase, Long prescriptionLineId, String noRxReason,
                             Long authorisedBy, Long witnessedBy, String collectedByName,
                             String collectedByIdNo, Instant dispensedAt, Long dispensedBy) {
        this.companyId = companyId;
        this.branchId = branchId;
        this.entryKind = DispenseKind.DISPENSE;
        this.sourceUid = sourceUid;
        this.salesInvoiceLineId = salesInvoiceLineId;
        this.productId = productId;
        this.medicineClass = medicineClass;
        this.qtyInBase = qtyInBase;
        this.prescriptionLineId = prescriptionLineId;
        this.noRxReason = noRxReason;
        this.authorisedBy = authorisedBy;
        this.witnessedBy = witnessedBy;
        this.collectedByName = collectedByName;
        this.collectedByIdNo = collectedByIdNo;
        this.dispensedAt = dispensedAt;
        this.dispensedBy = dispensedBy;
        this.createdBy = dispensedBy;
    }

    /** A row taking {@code qty} (positive) of this one back. */
    public MedicineDispense reversal(String reversingUid, BigDecimal qty, Long actorId) {
        MedicineDispense r = new MedicineDispense(companyId, branchId, reversingUid,
                salesInvoiceLineId, productId, medicineClass, qty.negate(), prescriptionLineId,
                noRxReason, authorisedBy, witnessedBy, collectedByName, collectedByIdNo,
                Instant.now(), actorId);
        r.entryKind = DispenseKind.REVERSAL;
        r.reversesId = id;
        return r;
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
