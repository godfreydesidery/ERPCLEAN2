package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.AssignBatchRequest;
import com.erp.modules.stock.domain.dto.BatchShare;
import com.erp.modules.stock.domain.dto.ProductBatches;
import com.erp.modules.stock.domain.dto.StockBatchDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;

/** What is in stock by batch, and giving a batch to stock that has none (ADR-0083). */
public interface BatchStockService {

    /**
     * Batches with stock, for the products that have any; others are left out, so most companies get
     * an empty map from one query. {@code locationId} null means the branch's default location, which
     * is where sales take their stock.
     */
    Map<Long, ProductBatches> batchesOf(Long companyId, Long branchId, Long locationId,
                                        Collection<Long> productIds);

    /** Stock at the location ({@code null} = the branch's default), batched or not. */
    BigDecimal onHandAt(Long companyId, Long branchId, Long locationId, Long productId);

    /** Which batches {@code qty} would leave from, by the same rule the stock posting uses. */
    java.util.List<BatchShare> plan(ProductBatches stock, BigDecimal qty, LocalDate today);

    /** Gives a batch to stock with none. On hand does not change. */
    StockBatchDto assign(AssignBatchRequest request);
}
