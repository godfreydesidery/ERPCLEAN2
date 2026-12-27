package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.entity.SaleLineBatch;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The batches sold on sale and delivery lines (ADR-0083). */
public interface SaleLineBatchRepository extends JpaRepository<SaleLineBatch, Long> {

    List<SaleLineBatch> findByCompanyIdAndSalesInvoiceLineIdInOrderByIdAsc(
            Long companyId, Collection<Long> lineIds);

    List<SaleLineBatch> findByCompanyIdAndDeliveryLineIdInOrderByIdAsc(
            Long companyId, Collection<Long> lineIds);

    /** Clears DRAFT lines, before they are planned again or deleted. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("DELETE FROM SaleLineBatch b WHERE b.companyId = :companyId AND b.salesInvoiceLineId IN :lineIds")
    int deleteDraftBatches(@Param("companyId") Long companyId,
                           @Param("lineIds") Collection<Long> lineIds);

    /** A batch quantity already sold whose stock posting is still on its way. */
    interface Pending {
        Long getProductId();

        String getLotNumber();

        BigDecimal getQty();
    }

    @Query(value = """
            SELECT b.product_id AS "productId", b.lot_number AS "lotNumber", sum(b.qty_in_base) AS "qty"
              FROM sale_line_batches b
              LEFT JOIN sales_invoice_lines il ON il.id = b.sales_invoice_line_id
              LEFT JOIN sales_invoices i       ON i.id = il.invoice_id
              LEFT JOIN delivery_lines dl      ON dl.id = b.delivery_line_id
              LEFT JOIN deliveries d           ON d.id = dl.delivery_id
             WHERE b.company_id = :companyId AND b.branch_id = :branchId
               AND b.product_id IN (:productIds)
               AND b.created_at > now() - interval '1 day'
               AND (d.id IS NOT NULL OR i.finalised_at IS NOT NULL)
               AND NOT EXISTS (SELECT 1 FROM stock_movements m
                                WHERE m.source_document_type =
                                      CASE WHEN d.id IS NULL THEN 'SALES_INVOICE' ELSE 'DELIVERY' END
                                  AND m.source_document_uid = COALESCE(d.uid, i.uid)
                                  AND m.product_id = b.product_id)
             GROUP BY b.product_id, b.lot_number
            """, nativeQuery = true)
    List<Pending> findPending(@Param("companyId") Long companyId, @Param("branchId") Long branchId,
                              @Param("productIds") Collection<Long> productIds);
}
