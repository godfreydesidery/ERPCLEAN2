package com.erp.modules.products.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

/** An attribute the group varies by; {@code position} is the order used in names. */
@Getter
@Entity
@Table(name = "product_variant_group_attributes")
public class ProductVariantGroupAttribute {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "group_id", nullable = false, updatable = false)
    private Long groupId;

    @Column(name = "attribute_id", nullable = false, updatable = false)
    private Long attributeId;

    @Column(name = "position", nullable = false, updatable = false)
    private short position;

    protected ProductVariantGroupAttribute() {
        // JPA
    }

    public ProductVariantGroupAttribute(Long companyId, Long groupId, Long attributeId,
                                        short position) {
        this.companyId = companyId;
        this.groupId = groupId;
        this.attributeId = attributeId;
        this.position = position;
    }
}
