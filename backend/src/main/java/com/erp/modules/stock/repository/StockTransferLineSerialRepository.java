package com.erp.modules.stock.repository;

import com.erp.modules.stock.domain.entity.StockTransferLineSerial;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** The tracked units on transfer lines (V124, ADR-0078). */
public interface StockTransferLineSerialRepository
        extends JpaRepository<StockTransferLineSerial, Long> {

    List<StockTransferLineSerial> findByCompanyIdAndStockTransferLineIdInOrderByIdAsc(
            Long companyId, Collection<Long> stockTransferLineIds);
}
