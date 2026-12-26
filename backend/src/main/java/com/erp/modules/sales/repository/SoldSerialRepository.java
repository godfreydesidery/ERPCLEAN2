package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.entity.SoldSerial;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The IMEI / serial numbers on sale and delivery lines (V123, ADR-0078). */
public interface SoldSerialRepository extends JpaRepository<SoldSerial, Long> {

    List<SoldSerial> findByCompanyIdAndSalesInvoiceLineIdInOrderByIdAsc(
            Long companyId, Collection<Long> lineIds);

    List<SoldSerial> findByCompanyIdAndDeliveryLineIdInOrderByIdAsc(
            Long companyId, Collection<Long> lineIds);

    /** The live row of a unit, locked: a second sale of it waits here and then sees the outcome. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s FROM SoldSerial s
            WHERE s.companyId = :companyId
              AND s.productId = :productId
              AND s.serialNumber = :serialNumber
              AND s.releasedAt IS NULL
            """)
    Optional<SoldSerial> lockLive(@Param("companyId") Long companyId,
                                  @Param("productId") Long productId,
                                  @Param("serialNumber") String serialNumber);

    /** The uid of the invoice or delivery a row is on. */
    @Query(value = """
            SELECT COALESCE(i.uid, d.uid)
            FROM sold_serials x
            LEFT JOIN sales_invoice_lines il ON il.id = x.sales_invoice_line_id
            LEFT JOIN sales_invoices i       ON i.id = il.invoice_id
            LEFT JOIN delivery_lines dl      ON dl.id = x.delivery_line_id
            LEFT JOIN deliveries d           ON d.id = dl.delivery_id
            WHERE x.company_id = :companyId AND x.id = :id
            """, nativeQuery = true)
    Optional<String> findDocumentUid(@Param("companyId") Long companyId, @Param("id") Long id);

    /** What a row is on, as {@code [invoice or delivery number, customer name]}; no number on a draft. */
    @Query(value = """
            SELECT COALESCE(i.invoice_number, d.delivery_number), cu.display_name
            FROM sold_serials x
            LEFT JOIN sales_invoice_lines il ON il.id = x.sales_invoice_line_id
            LEFT JOIN sales_invoices i       ON i.id = il.invoice_id
            LEFT JOIN delivery_lines dl      ON dl.id = x.delivery_line_id
            LEFT JOIN deliveries d           ON d.id = dl.delivery_id
            LEFT JOIN customers cu           ON cu.id = COALESCE(i.customer_id, d.customer_id)
            WHERE x.company_id = :companyId AND x.id = :id
            """, nativeQuery = true)
    List<Object[]> findDocumentLabel(@Param("companyId") Long companyId, @Param("id") Long id);

    /** Drops the numbers of DRAFT lines (never sold), before the lines themselves go. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("DELETE FROM SoldSerial s WHERE s.companyId = :companyId AND s.salesInvoiceLineId IN :lineIds")
    int deleteDraftNumbers(@Param("companyId") Long companyId,
                           @Param("lineIds") Collection<Long> lineIds);
}
