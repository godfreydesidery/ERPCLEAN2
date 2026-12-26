package com.erp.modules.pharmacy.repository;

import com.erp.modules.pharmacy.domain.entity.ProductMedicine;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;

public interface ProductMedicineRepository extends JpaRepository<ProductMedicine, Long> {

    Optional<ProductMedicine> findByCompanyIdAndProductId(Long companyId, Long productId);

    List<ProductMedicine> findByCompanyIdAndProductIdIn(Long companyId, Collection<Long> productIds);

    List<ProductMedicine> findByCompanyIdAndControlledSinceIsNotNull(Long companyId);

    @Query("SELECT m.productId FROM ProductMedicine m WHERE m.companyId = :companyId "
            + "AND LOWER(m.genericName) LIKE LOWER(CONCAT('%', CAST(:q AS String), '%'))")
    List<Long> findProductIdsByCompanyIdAndGenericName(@Param("companyId") Long companyId,
                                                      @Param("q") String q);

    @Query("SELECT DISTINCT TRIM(m.genericName) FROM ProductMedicine m "
            + "WHERE m.companyId = :companyId AND m.genericName IS NOT NULL "
            + "AND LOWER(m.genericName) LIKE LOWER(CONCAT('%', CAST(:q AS String), '%')) "
            + "ORDER BY 1")
    List<String> findGenericNames(@Param("companyId") Long companyId, @Param("q") String q,
                                  Pageable limit);

    @Query("SELECT m FROM ProductMedicine m WHERE m.companyId = :companyId "
            + "AND LOWER(TRIM(m.genericName)) = LOWER(TRIM(CAST(:generic AS String)))")
    List<ProductMedicine> findByCompanyIdAndSameGeneric(@Param("companyId") Long companyId,
                                                        @Param("generic") String generic);
}
