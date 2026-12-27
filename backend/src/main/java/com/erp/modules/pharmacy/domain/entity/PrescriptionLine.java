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
import lombok.Getter;

/** One medicine on a prescription; {@code qtyInBase} is for one supply, repeats not included. */
@Entity
@Table(name = "prescription_lines")
@Getter
public class PrescriptionLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "uid", nullable = false, updatable = false, length = 26)
    private String uid;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "prescription_id", nullable = false, updatable = false)
    private Long prescriptionId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private short lineNo;

    @Column(name = "product_id", nullable = false, updatable = false)
    private Long productId;

    @Column(name = "product_name", nullable = false, updatable = false, length = 200)
    private String productName;

    @Column(name = "directions", updatable = false, length = 255)
    private String directions;

    @Column(name = "qty_in_base", nullable = false, updatable = false, precision = 19, scale = 6)
    private BigDecimal qtyInBase;

    @Column(name = "allow_equal", nullable = false, updatable = false)
    private boolean allowEqual;

    protected PrescriptionLine() {
        // JPA
    }

    public PrescriptionLine(Long companyId, Long prescriptionId, int lineNo, Long productId,
                            String productName, String directions, BigDecimal qtyInBase,
                            boolean allowEqual) {
        this.companyId = companyId;
        this.prescriptionId = prescriptionId;
        this.lineNo = (short) lineNo;
        this.productId = productId;
        this.productName = productName;
        this.directions = directions;
        this.qtyInBase = qtyInBase;
        this.allowEqual = allowEqual;
    }

    @PrePersist
    void assignUid() {
        if (uid == null) {
            uid = Ulid.next();
        }
    }
}
