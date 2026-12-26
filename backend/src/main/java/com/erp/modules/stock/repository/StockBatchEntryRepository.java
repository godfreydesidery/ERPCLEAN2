package com.erp.modules.stock.repository;

import com.erp.modules.stock.domain.entity.StockBatchEntry;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The changes behind every batch quantity (ADR-0083). */
public interface StockBatchEntryRepository extends JpaRepository<StockBatchEntry, Long> {

    /** What a set of documents did to one batch number so far: below zero means still out. */
    interface NetByLot {
        String getLotNumber();

        LocalDate getManufactureDate();

        LocalDate getExpiryDate();

        BigDecimal getNet();
    }

    /**
     * Net effect of some documents' movements on each batch number of a product, the first batch used
     * first. {@code locationId} null means every location.
     */
    @Query(value = """
            SELECT b.lot_number AS "lotNumber", min(b.manufacture_date) AS "manufactureDate",
                   min(b.expiry_date) AS "expiryDate", sum(e.quantity) AS "net"
              FROM stock_movements m
              JOIN stock_batch_entries e ON e.stock_movement_id = m.id
              JOIN stock_batches b ON b.id = e.stock_batch_id
             WHERE m.company_id = :companyId
               AND m.source_document_uid IN (:documentUids)
               AND m.product_id = :productId
               AND m.movement_type IN (:types)
               AND (CAST(:locationId AS bigint) IS NULL OR m.location_id = :locationId)
             GROUP BY b.lot_number
             ORDER BY min(e.id)
            """, nativeQuery = true)
    List<NetByLot> netByLot(@Param("companyId") Long companyId,
                            @Param("documentUids") Collection<String> documentUids,
                            @Param("productId") Long productId,
                            @Param("types") Collection<String> types,
                            @Param("locationId") Long locationId);
}
