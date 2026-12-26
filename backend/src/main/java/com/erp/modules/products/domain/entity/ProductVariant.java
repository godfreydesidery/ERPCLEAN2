package com.erp.modules.products.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.Getter;

/** Puts a product in a variant group. The product is the key: it is in at most one group. */
@Getter
@Entity
@Table(name = "product_variants")
public class ProductVariant {

    @Id
    @Column(name = "product_id")
    private Long productId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "group_id", nullable = false, updatable = false)
    private Long groupId;

    /** The value ids, sorted and joined ("12-31"): the database refuses the same mix twice. */
    @Column(name = "variant_key", nullable = false, updatable = false, length = 200)
    private String variantKey;

    /** Null until saved, which is also how Spring Data tells a new row from an old one. */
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

    protected ProductVariant() {
        // JPA
    }

    public ProductVariant(Long companyId, Long productId, Long groupId, String variantKey,
                          Long createdBy) {
        this.companyId = companyId;
        this.productId = productId;
        this.groupId = groupId;
        this.variantKey = variantKey;
        this.createdBy = createdBy;
    }
}
