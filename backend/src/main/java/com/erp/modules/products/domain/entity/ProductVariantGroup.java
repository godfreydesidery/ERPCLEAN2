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

/**
 * Products that are the same item in different colours or sizes, such as "Samsung A15" (#489,
 * ADR-0079). It holds only a name: each variant is an ordinary product with its own price and stock.
 */
@Getter
@Entity
@Table(name = "product_variant_groups")
public class ProductVariantGroup extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "name", nullable = false, length = 160)
    @Setter
    private String name;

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

    protected ProductVariantGroup() {
        // JPA
    }

    public ProductVariantGroup(Long companyId, String name, Long createdBy) {
        this.companyId = companyId;
        this.name = name;
        this.createdBy = createdBy;
    }
}
