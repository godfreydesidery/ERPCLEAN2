package com.erp.modules.products.repository;

import com.erp.modules.products.domain.entity.Product;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findByUid(String uid);

    Optional<Product> findByCompanyIdAndUid(Long companyId, String uid);

    /** Tenant-scoped id lookup — returns empty when the product exists but belongs to a different company. */
    Optional<Product> findByCompanyIdAndId(Long companyId, Long id);

    /** Whether the company tracks any item by IMEI / serial number (ADR-0078). */
    boolean existsByCompanyIdAndSerialTrackedTrue(Long companyId);

    /** Which of these stock items are tracked by IMEI / serial number (ADR-0078). */
    @Query("""
            SELECT p.id FROM Product p
            WHERE p.companyId = :companyId AND p.id IN :ids
              AND p.serialTracked = true AND p.stockable = true
            """)
    List<Long> findSerialTrackedIds(@Param("companyId") Long companyId,
                                    @Param("ids") java.util.Collection<Long> ids);

    /**
     * Tenant-scoped BATCH uid lookup — the whole point of the batch price read (a POS search page
     * asks for up to ~60 products in one request, not 60 requests). The company predicate is applied
     * in the DB, so a foreign-company uid simply does not come back; the caller never sees it and
     * cannot tell it apart from a uid that does not exist.
     *
     * <p>{@code JOIN FETCH} on the base unit because every returned row is priced in (and labelled
     * with) its base unit when the request names no unit — without the fetch that is one extra
     * lazy-load query per product.
     */
    @Query("SELECT p FROM Product p JOIN FETCH p.baseUnit "
            + "WHERE p.companyId = :companyId AND p.uid IN :uids")
    List<Product> findByCompanyIdAndUidIn(@Param("companyId") Long companyId,
                                          @Param("uids") Collection<String> uids);

    Optional<Product> findByCompanyIdAndCode(Long companyId, String code);

    @Query("SELECT p.id FROM Product p WHERE p.companyId = :companyId "
            + "AND LOWER(p.category) = LOWER(:category)")
    java.util.List<Long> findIdsByCategory(@Param("companyId") Long companyId,
                                           @Param("category") String category);

    boolean existsByCompanyIdAndCode(Long companyId, String code);

    /**
     * Case-insensitive, whitespace-trimmed NAME uniqueness within a company, across ALL statuses —
     * mirrors the DB index {@code uq_product_company_name_ci}. Used to fail fast with a friendly
     * message before the DB constraint fires.
     */
    @Query("SELECT COUNT(p) > 0 FROM Product p WHERE p.companyId = :companyId "
            + "AND LOWER(TRIM(p.name)) = LOWER(TRIM(:name))")
    boolean existsByCompanyIdAndNormalizedName(@Param("companyId") Long companyId,
                                               @Param("name") String name);

    /** As above, excluding the row being updated. */
    @Query("SELECT COUNT(p) > 0 FROM Product p WHERE p.companyId = :companyId "
            + "AND LOWER(TRIM(p.name)) = LOWER(TRIM(:name)) AND p.id <> :excludeId")
    boolean existsByCompanyIdAndNormalizedNameExcludingId(@Param("companyId") Long companyId,
                                                          @Param("name") String name,
                                                          @Param("excludeId") Long excludeId);

    Page<Product> findByCompanyId(Long companyId, Pageable pageable);

    /**
     * Search within a company by name (case-insensitive contains), code (case-insensitive
     * contains), or an exact barcode match. Contains (not prefix) on name/code per the brief —
     * matches mid-name words and partial codes; barcode is matched exactly because scans deliver
     * the full symbol. The barcode predicate is an {@code EXISTS} subquery (not a join) so a
     * product with several barcodes is never duplicated in the page and pagination stays correct.
     */
    @Query("""
            SELECT p FROM Product p
            WHERE p.companyId = :companyId
              AND (:q IS NULL OR
                   LOWER(p.name) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(p.code) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR EXISTS (SELECT 1 FROM ProductBarcode b
                              WHERE b.product = p AND b.barcode = :q))
            """)
    Page<Product> search(@Param("companyId") Long companyId,
                         @Param("q") String q,
                         Pageable pageable);

    /**
     * {@link #search} within one category (the till's category buttons). The category matches
     * trimmed and case-insensitive, the way {@link #findCategories} lists it.
     */
    @Query("""
            SELECT p FROM Product p
            WHERE p.companyId = :companyId
              AND LOWER(TRIM(p.category)) = LOWER(TRIM(:category))
              AND (:q IS NULL OR
                   LOWER(p.name) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(p.code) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR EXISTS (SELECT 1 FROM ProductBarcode b
                              WHERE b.product = p AND b.barcode = :q))
            """)
    Page<Product> searchInCategory(@Param("companyId") Long companyId,
                                   @Param("q") String q,
                                   @Param("category") String category,
                                   Pageable pageable);

    /**
     * {@link #search} / {@link #searchInCategory} limited to the items sold at {@code branchId}
     * (ADR-0073 D-1: no branch rows = sold everywhere; rows = only where active). {@code q} and
     * {@code category} are optional. The till's catalogue and its offline cache read through this.
     */
    @Query("""
            SELECT p FROM Product p
            WHERE p.companyId = :companyId
              AND (CAST(:category AS String) IS NULL
                   OR LOWER(TRIM(p.category)) = LOWER(TRIM(CAST(:category AS String))))
              AND (CAST(:q AS String) IS NULL OR
                   LOWER(p.name) LIKE LOWER(CONCAT('%', CAST(:q AS String), '%'))
                   OR LOWER(p.code) LIKE LOWER(CONCAT('%', CAST(:q AS String), '%'))
                   OR EXISTS (SELECT 1 FROM ProductBarcode b
                              WHERE b.product = p AND b.barcode = CAST(:q AS String)))
              AND (NOT EXISTS (SELECT 1 FROM ProductBranch anyRow WHERE anyRow.product = p)
                   OR EXISTS (SELECT 1 FROM ProductBranch here
                              WHERE here.product = p AND here.branchId = :branchId
                                AND here.active = true))
            """)
    Page<Product> searchSoldAt(@Param("companyId") Long companyId,
                               @Param("q") String q,
                               @Param("category") String category,
                               @Param("branchId") Long branchId,
                               Pageable pageable);

    /** {@link #findCategories} counting only the items sold at {@code branchId} (ADR-0073). */
    @Query("""
            SELECT DISTINCT TRIM(p.category) FROM Product p
            WHERE p.companyId = :companyId AND p.sellable = true
              AND p.status = com.erp.platform.common.domain.MasterStatus.ACTIVE
              AND p.category IS NOT NULL AND TRIM(p.category) <> ''
              AND (NOT EXISTS (SELECT 1 FROM ProductBranch anyRow WHERE anyRow.product = p)
                   OR EXISTS (SELECT 1 FROM ProductBranch here
                              WHERE here.product = p AND here.branchId = :branchId
                                AND here.active = true))
            """)
    List<String> findCategoriesSoldAt(@Param("companyId") Long companyId,
                                      @Param("branchId") Long branchId);

    /** The categories of the company's active, sellable products, trimmed (may differ in case). */
    @Query("""
            SELECT DISTINCT TRIM(p.category) FROM Product p
            WHERE p.companyId = :companyId AND p.sellable = true
              AND p.status = com.erp.platform.common.domain.MasterStatus.ACTIVE
              AND p.category IS NOT NULL AND TRIM(p.category) <> ''
            """)
    List<String> findCategories(@Param("companyId") Long companyId);

    /**
     * Resolves a product uid to its owning company id — used by {@code ScopeGuard.companyIdOf}
     * (ADR-0007 D-10). Single-column JPQL projection avoids loading the full entity.
     */
    @Query("SELECT p.companyId FROM Product p WHERE p.uid = :uid")
    Optional<Long> findCompanyIdByUid(@Param("uid") String uid);

    /** PRD-17 bulk re-upload: the product with this name (case-insensitive, trimmed; unique per company). */
    @Query("SELECT p FROM Product p WHERE p.companyId = :companyId "
            + "AND LOWER(TRIM(p.name)) = LOWER(TRIM(:name))")
    java.util.List<Product> findByCompanyIdAndNormalizedName(@Param("companyId") Long companyId,
                                                          @Param("name") String name);

    /**
     * {@link #searchSoldAt} also matching the ids found by generic name (ADR-0087). A null branch
     * or category does not filter. Only used when the caller asks for generic matches.
     */
    @Query("""
            SELECT p FROM Product p
            WHERE p.companyId = :companyId
              AND (CAST(:category AS String) IS NULL
                   OR LOWER(TRIM(p.category)) = LOWER(TRIM(CAST(:category AS String))))
              AND (p.id IN :alsoIds
                   OR LOWER(p.name) LIKE LOWER(CONCAT('%', CAST(:q AS String), '%'))
                   OR LOWER(p.code) LIKE LOWER(CONCAT('%', CAST(:q AS String), '%'))
                   OR EXISTS (SELECT 1 FROM ProductBarcode b
                              WHERE b.product = p AND b.barcode = CAST(:q AS String)))
              AND (CAST(:branchId AS Long) IS NULL
                   OR NOT EXISTS (SELECT 1 FROM ProductBranch anyRow WHERE anyRow.product = p)
                   OR EXISTS (SELECT 1 FROM ProductBranch here
                              WHERE here.product = p AND here.branchId = :branchId
                                AND here.active = true))
            """)
    Page<Product> searchAlso(@Param("companyId") Long companyId,
                             @Param("q") String q,
                             @Param("category") String category,
                             @Param("branchId") Long branchId,
                             @Param("alsoIds") java.util.Collection<Long> alsoIds,
                             Pageable pageable);
}
