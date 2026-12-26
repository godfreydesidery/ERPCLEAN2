package com.erp.modules.products.repository;

import com.erp.modules.products.domain.dto.VariantLabelRow;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.ProductVariant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, Long> {

    Optional<ProductVariant> findByCompanyIdAndProductId(Long companyId, Long productId);

    boolean existsByCompanyIdAndGroupIdAndVariantKey(Long companyId, Long groupId, String variantKey);

    @Query("SELECT v.groupId, COUNT(v) FROM ProductVariant v WHERE v.companyId = :companyId "
            + "AND v.groupId IN :groupIds GROUP BY v.groupId")
    List<Object[]> countByGroup(@Param("companyId") Long companyId,
                                @Param("groupIds") Collection<Long> groupIds);

    /**
     * Group and attribute values of a page of products, in ONE query: a row per product and
     * attribute, in naming order. Products in no group, or in an archived one, give no rows.
     */
    @Query("""
            SELECT new com.erp.modules.products.domain.dto.VariantLabelRow(
                v.productId, g.uid, g.name, a.uid, a.name, val.uid, val.value, val.sortOrder)
            FROM ProductVariant v
            JOIN ProductVariantGroup g ON g.id = v.groupId
            JOIN ProductVariantValue pv ON pv.productId = v.productId
            JOIN ProductAttribute a ON a.id = pv.attributeId
            JOIN ProductAttributeValue val ON val.id = pv.attributeValueId
            JOIN ProductVariantGroupAttribute ga ON ga.groupId = g.id AND ga.attributeId = a.id
            WHERE v.companyId = :companyId AND v.productId IN :productIds
              AND g.status = com.erp.platform.common.domain.MasterStatus.ACTIVE
            ORDER BY v.productId, ga.position
            """)
    List<VariantLabelRow> findLabels(@Param("companyId") Long companyId,
                                     @Param("productIds") Collection<Long> productIds);

    /** The same rows for one whole group, archived or not (the office's matrix). */
    @Query("""
            SELECT new com.erp.modules.products.domain.dto.VariantLabelRow(
                v.productId, g.uid, g.name, a.uid, a.name, val.uid, val.value, val.sortOrder)
            FROM ProductVariant v
            JOIN ProductVariantGroup g ON g.id = v.groupId
            JOIN ProductVariantValue pv ON pv.productId = v.productId
            JOIN ProductAttribute a ON a.id = pv.attributeId
            JOIN ProductAttributeValue val ON val.id = pv.attributeValueId
            JOIN ProductVariantGroupAttribute ga ON ga.groupId = g.id AND ga.attributeId = a.id
            WHERE v.companyId = :companyId AND v.groupId = :groupId
            ORDER BY v.productId, ga.position
            """)
    List<VariantLabelRow> findLabelsOfGroup(@Param("companyId") Long companyId,
                                            @Param("groupId") Long groupId);

    @Query("SELECT p FROM Product p JOIN FETCH p.baseUnit JOIN ProductVariant v ON v.productId = p.id "
            + "WHERE v.companyId = :companyId AND v.groupId = :groupId")
    List<Product> findProductsOfGroup(@Param("companyId") Long companyId,
                                      @Param("groupId") Long groupId);

    /** What a till may sell of a group: active, sellable, and on this branch's menu (ADR-0073). */
    @Query("""
            SELECT p FROM Product p JOIN FETCH p.baseUnit JOIN ProductVariant v ON v.productId = p.id
            WHERE v.companyId = :companyId AND v.groupId = :groupId AND p.sellable = true
              AND p.status = com.erp.platform.common.domain.MasterStatus.ACTIVE
              AND (NOT EXISTS (SELECT 1 FROM ProductBranch anyRow WHERE anyRow.product = p)
                   OR EXISTS (SELECT 1 FROM ProductBranch here
                              WHERE here.product = p AND here.branchId = :branchId
                                AND here.active = true))
            """)
    List<Product> findSellableOfGroupAt(@Param("companyId") Long companyId,
                                        @Param("groupId") Long groupId,
                                        @Param("branchId") Long branchId);
}
