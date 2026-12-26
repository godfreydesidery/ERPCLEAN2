package com.erp.modules.stock.repository;

import com.erp.modules.stock.domain.entity.StockSerial;
import com.erp.modules.stock.domain.enums.SerialStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data repository for {@link StockSerial} (ADR-0028 D-7/D-10).
 */
public interface StockSerialRepository extends JpaRepository<StockSerial, Long> {

    Optional<StockSerial> findByUid(String uid);

    /** Lookup by serial number within a company-product scope (uniqueness enforced by DB). */
    Optional<StockSerial> findByCompanyIdAndProductIdAndSerialNumber(
            Long companyId, Long productId, String serialNumber);

    /**
     * The same units under a row lock held to the end of the transaction, in id order, so two sales
     * (or a sale and a transfer) of one unit are decided one after the other (ADR-0078).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT ss FROM StockSerial ss
            WHERE ss.companyId = :companyId
              AND ss.productId = :productId
              AND ss.serialNumber IN :serialNumbers
            ORDER BY ss.id
            """)
    List<StockSerial> lockAll(@Param("companyId") Long companyId,
                              @Param("productId") Long productId,
                              @Param("serialNumbers") Collection<String> serialNumbers);

    /**
     * {@link #lockAll} for numbers recorded before they had one spelling (ADR-0078): the stored value
     * is compared in upper case. Reads every number of the product, so it is asked only for numbers
     * that {@link #lockAll} did not find.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT ss FROM StockSerial ss
            WHERE ss.companyId = :companyId
              AND ss.productId = :productId
              AND UPPER(ss.serialNumber) IN :serialNumbers
            ORDER BY ss.id
            """)
    List<StockSerial> lockAllAnyCase(@Param("companyId") Long companyId,
                                     @Param("productId") Long productId,
                                     @Param("serialNumbers") Collection<String> serialNumbers);

    /** One such unit without a lock, oldest first; {@code serialNumber} in upper case. */
    @Query("""
            SELECT ss FROM StockSerial ss
            WHERE ss.companyId = :companyId
              AND ss.productId = :productId
              AND UPPER(ss.serialNumber) = :serialNumber
            ORDER BY ss.id
            """)
    List<StockSerial> findAnyCase(@Param("companyId") Long companyId,
                                  @Param("productId") Long productId,
                                  @Param("serialNumber") String serialNumber);

    /** Where these numbers are in stock, as {@code [location_id, branch_id]}; upper case, no lock. */
    @Query("""
            SELECT DISTINCT ss.locationId, ss.branchId FROM StockSerial ss
            WHERE ss.companyId = :companyId
              AND ss.productId = :productId
              AND UPPER(ss.serialNumber) IN :serialNumbers
              AND ss.serialStatus = 'IN_STOCK'
              AND ss.locationId IS NOT NULL
            """)
    List<Object[]> findPlacesInStock(@Param("companyId") Long companyId,
                                     @Param("productId") Long productId,
                                     @Param("serialNumbers") Collection<String> serialNumbers);

    /** Whether a transfer ever named this unit, so its place is known and not left over (ADR-0078). */
    @Query(value = """
            SELECT EXISTS (
                SELECT 1 FROM stock_transfer_line_serials t
                JOIN stock_transfer_lines l ON l.id = t.stock_transfer_line_id
                WHERE t.company_id = :companyId
                  AND l.product_id = :productId
                  AND t.serial_number = :serialNumber)
            """, nativeQuery = true)
    boolean wasTransferred(@Param("companyId") Long companyId,
                           @Param("productId") Long productId,
                           @Param("serialNumber") String serialNumber);

    /**
     * The uid of the sale or delivery a unit is on right now ({@code sold_serials} belongs to the
     * sales module, so it is read as a scalar, like the other cross-module reads), or empty.
     */
    @Query(value = """
            SELECT COALESCE(i.uid, d.uid)
            FROM sold_serials x
            LEFT JOIN sales_invoice_lines il ON il.id = x.sales_invoice_line_id
            LEFT JOIN sales_invoices i       ON i.id = il.invoice_id
            LEFT JOIN delivery_lines dl      ON dl.id = x.delivery_line_id
            LEFT JOIN deliveries d           ON d.id = dl.delivery_id
            WHERE x.company_id = :companyId
              AND x.product_id = :productId
              AND x.serial_number = :serialNumber
              AND x.released_at IS NULL
            """, nativeQuery = true)
    Optional<String> findLiveSaleUid(@Param("companyId") Long companyId,
                                     @Param("productId") Long productId,
                                     @Param("serialNumber") String serialNumber);

    /** Paged serial list by location and product (IN_STOCK filter common). */
    Page<StockSerial> findByCompanyIdAndLocationIdAndProductIdAndSerialStatus(
            Long companyId, Long locationId, Long productId, SerialStatus status, Pageable pageable);

    /** Paged serial lookup by product (all statuses — for the lookup/history view FR-INVD-27). */
    Page<StockSerial> findByCompanyIdAndProductId(Long companyId, Long productId, Pageable pageable);

    /** Count of IN_STOCK serials at a location for integrity invariant check (BR-INVD-11). */
    @Query("""
            SELECT COUNT(ss)
            FROM StockSerial ss
            WHERE ss.companyId = :companyId
              AND ss.locationId = :locationId
              AND ss.productId = :productId
              AND ss.serialStatus = 'IN_STOCK'
            """)
    long countInStockAtLocation(
            @Param("companyId") Long companyId,
            @Param("locationId") Long locationId,
            @Param("productId") Long productId);

    /** ScopeGuard resolution (D-10). */
    @Query("SELECT ss.companyId FROM StockSerial ss WHERE ss.uid = :uid")
    Optional<Long> findCompanyIdByUid(@Param("uid") String uid);
}
