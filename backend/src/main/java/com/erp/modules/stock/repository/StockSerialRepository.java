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
