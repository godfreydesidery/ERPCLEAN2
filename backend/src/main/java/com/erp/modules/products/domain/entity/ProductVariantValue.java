package com.erp.modules.products.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

/** The value one variant has for one attribute: this phone is Black. */
@Getter
@Entity
@Table(name = "product_variant_values")
public class ProductVariantValue {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "product_id", nullable = false, updatable = false)
    private Long productId;

    @Column(name = "attribute_id", nullable = false, updatable = false)
    private Long attributeId;

    @Column(name = "attribute_value_id", nullable = false, updatable = false)
    private Long attributeValueId;

    protected ProductVariantValue() {
        // JPA
    }

    public ProductVariantValue(Long companyId, Long productId, Long attributeId,
                               Long attributeValueId) {
        this.companyId = companyId;
        this.productId = productId;
        this.attributeId = attributeId;
        this.attributeValueId = attributeValueId;
    }
}
