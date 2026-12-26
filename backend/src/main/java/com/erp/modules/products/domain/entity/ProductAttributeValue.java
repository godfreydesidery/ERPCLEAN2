package com.erp.modules.products.domain.entity;

import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/** One choice of an attribute, such as Black or 128GB (#489, ADR-0079). */
@Getter
@Entity
@Table(name = "product_attribute_values")
public class ProductAttributeValue extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "attribute_id", nullable = false, updatable = false)
    private Long attributeId;

    @Column(name = "value", nullable = false, length = 40)
    @Setter
    private String value;

    /** 64GB before 128GB, which the alphabet gets wrong. */
    @Column(name = "sort_order", nullable = false)
    @Setter
    private short sortOrder;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Setter
    private MasterStatus status = MasterStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    @Setter
    private Instant updatedAt;

    @Column(name = "updated_by")
    @Setter
    private Long updatedBy;

    protected ProductAttributeValue() {
        // JPA
    }

    public ProductAttributeValue(Long companyId, Long attributeId, String value, short sortOrder,
                                 Long createdBy) {
        this.companyId = companyId;
        this.attributeId = attributeId;
        this.value = value;
        this.sortOrder = sortOrder;
        this.createdBy = createdBy;
    }
}
