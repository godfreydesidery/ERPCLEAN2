package com.erp.modules.pharmacy.domain.entity;

import com.erp.modules.pharmacy.domain.enums.MedicineClass;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.Getter;

/** The medicine details of one product (ADR-0087); the product id is the key. */
@Entity
@Table(name = "product_medicines")
@Getter
public class ProductMedicine {

    @Id
    @Column(name = "product_id")
    private Long productId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "generic_name", length = 200)
    private String genericName;

    @Column(name = "strength", length = 80)
    private String strength;

    @Column(name = "dosage_form", length = 40)
    private String dosageForm;

    @Enumerated(EnumType.STRING)
    @Column(name = "medicine_class", nullable = false, length = 12)
    private MedicineClass medicineClass = MedicineClass.GENERAL;

    /** Set once and never cleared, so changing the class cannot hide the register. */
    @Column(name = "controlled_since")
    private Instant controlledSince;

    @Version
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected ProductMedicine() {
        // JPA
    }

    public ProductMedicine(Long productId, Long companyId, Long actorId) {
        this.productId = productId;
        this.companyId = companyId;
        this.createdBy = actorId;
    }

    public void classify(String genericName, String strength, String dosageForm,
                         MedicineClass medicineClass, Long actorId) {
        this.genericName = genericName;
        this.strength = strength;
        this.dosageForm = dosageForm;
        this.medicineClass = medicineClass;
        if (medicineClass == MedicineClass.CONTROLLED && controlledSince == null) {
            this.controlledSince = Instant.now();
        }
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }
}
