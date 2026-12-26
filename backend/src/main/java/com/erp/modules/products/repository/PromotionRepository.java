package com.erp.modules.products.repository;

import com.erp.modules.products.domain.entity.Promotion;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PromotionRepository extends JpaRepository<Promotion, Long> {

    Optional<Promotion> findByUid(String uid);

    @Query("SELECT p.companyId FROM Promotion p WHERE p.uid = :uid")
    Optional<Long> findCompanyIdByUid(@Param("uid") String uid);

    Page<Promotion> findByCompanyId(Long companyId, Pageable pageable);

    boolean existsByCompanyIdAndCode(Long companyId, String code);

    /** Mirrors the DB index {@code uq_promotion_company_name_ci}; {@code exceptId} 0 = none. */
    @Query("""
            SELECT COUNT(p) > 0 FROM Promotion p
            WHERE p.companyId = :companyId AND LOWER(TRIM(p.name)) = LOWER(TRIM(:name))
              AND p.id <> :exceptId
            """)
    boolean nameTaken(@Param("companyId") Long companyId, @Param("name") String name,
                      @Param("exceptId") Long exceptId);

    Optional<Promotion> findByCompanyIdAndUid(Long companyId, String uid);

    Optional<Promotion> findByCompanyIdAndId(Long companyId, Long id);

    /** Running offers whose dates touch {@code from..to}, best priority first. */
    @Query("""
            SELECT p FROM Promotion p
            WHERE p.companyId = :companyId
              AND p.status = 'ACTIVE'
              AND p.effectiveFrom <= :to
              AND p.effectiveTo >= :from
            ORDER BY p.priority DESC, p.uid ASC
            """)
    List<Promotion> findRunning(@Param("companyId") Long companyId,
                                @Param("from") LocalDate from,
                                @Param("to") LocalDate to);

    /** Locks limited offers, in id order, so two tills cannot both take the last use. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Promotion p WHERE p.companyId = :companyId AND p.id IN :ids ORDER BY p.id")
    List<Promotion> lockForUse(@Param("companyId") Long companyId, @Param("ids") Collection<Long> ids);

    /**
     * Find active promotions for a company matching (target=ALL or target=PRODUCT with
     * target_product_id, or target=CATEGORY matching the product's category) on businessDate,
     * ordered by priority DESC then uid ASC (deterministic tiebreak, OQ-SD-03).
     *
     * The caller filters target=CATEGORY by category string in Java after the query — cheaper than
     * a nullable string LIKE in SQL for this small result set.
     */
    @Query("""
            SELECT p FROM Promotion p
            WHERE p.companyId = :companyId
              AND p.status = 'ACTIVE'
              AND p.effectiveFrom <= :date
              AND p.effectiveTo >= :date
              AND (
                  p.target = 'ALL'
                  OR (p.target = 'PRODUCT' AND p.targetProductId = :productId)
                  OR p.target = 'CATEGORY'
              )
            ORDER BY p.priority DESC, p.uid ASC
            """)
    List<Promotion> findActiveForProduct(
            @Param("companyId") Long companyId,
            @Param("productId") Long productId,
            @Param("date") LocalDate date);
}
