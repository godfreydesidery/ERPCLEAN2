package com.erp.modules.stock.repository;

import com.erp.modules.stock.domain.entity.StockCountLine;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data repository for {@link StockCountLine} (ADR-0028 D-6).
 */
public interface StockCountLineRepository extends JpaRepository<StockCountLine, Long> {

    /** All lines for a count, ordered by line_no. */
    List<StockCountLine> findByStockCountIdOrderByLineNoAsc(Long stockCountId);

    /** Lines per count, for a page of counts: one {@code [stockCountId, lines]} row each. */
    @Query("SELECT l.stockCountId, COUNT(l) FROM StockCountLine l"
            + " WHERE l.companyId = :companyId AND l.stockCountId IN :countIds"
            + " GROUP BY l.stockCountId")
    List<Object[]> countLinesByCount(@Param("companyId") Long companyId,
                                     @Param("countIds") Collection<Long> countIds);

    /** Find by uid. */
    Optional<StockCountLine> findByUid(String uid);
}
