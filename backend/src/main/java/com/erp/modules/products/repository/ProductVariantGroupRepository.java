package com.erp.modules.products.repository;

import com.erp.modules.products.domain.entity.ProductVariantGroup;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductVariantGroupRepository extends JpaRepository<ProductVariantGroup, Long> {

    Optional<ProductVariantGroup> findByUid(String uid);

    @Query("SELECT g FROM ProductVariantGroup g WHERE g.companyId = :companyId "
            + "AND LOWER(g.name) LIKE LOWER(CONCAT('%', :q, '%'))")
    Page<ProductVariantGroup> search(@Param("companyId") Long companyId, @Param("q") String q,
                                     Pageable pageable);

    /** By name as the unique index compares it: ignoring case and outer spaces. */
    @Query("SELECT g FROM ProductVariantGroup g WHERE g.companyId = :companyId "
            + "AND LOWER(TRIM(g.name)) = LOWER(TRIM(:name))")
    Optional<ProductVariantGroup> findByName(@Param("companyId") Long companyId,
                                             @Param("name") String name);

    @Query("SELECT COUNT(g) > 0 FROM ProductVariantGroup g WHERE g.companyId = :companyId "
            + "AND LOWER(TRIM(g.name)) = LOWER(TRIM(:name)) AND g.id <> :exceptId")
    boolean nameTaken(@Param("companyId") Long companyId, @Param("name") String name,
                      @Param("exceptId") Long exceptId);
}
