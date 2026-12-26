package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.AdjustStockRequest;
import com.erp.modules.stock.domain.dto.AdjustmentReasonDto;
import com.erp.modules.stock.domain.dto.OpeningBalanceRequest;
import com.erp.modules.stock.domain.dto.SetReorderLevelRequest;
import com.erp.modules.stock.domain.dto.StockMovementDto;
import com.erp.modules.stock.domain.dto.StockOnHandDto;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Manual stock operations and reads (ADR-0010 D-11).
 *
 * <p>Event-driven movements (GOODS_RECEIPT, SALE_ISSUE, SALE_REVERSAL, GOODS_RECEIPT_REVERSAL) are
 * NOT exposed here — they are posted by the system event consumers (D-5). There is no REST
 * endpoint for them (FR-STOCK-15).
 */
public interface StockService {

    /**
     * Record a manual ADJUSTMENT (+/-) for a stockable product at the caller's active branch.
     * reason is mandatory (BR-STOCK-05). Gate: STOCK.ADJUST. For user requests only: it applies
     * the ADR-0084 C-1 rules on who may use which reason. Documents post through AdjustmentPoster.
     */
    StockMovementDto adjust(AdjustStockRequest request);

    /** The reasons the caller may use, and in which direction (ADR-0084 C-1). */
    List<AdjustmentReasonDto> adjustmentReasons(boolean serialTracked);

    /**
     * Seed an OPENING_BALANCE for a never-tracked (product, active branch).
     * Rejected if any prior movement exists (D-11). Gate: STOCK.OPENING.
     */
    StockMovementDto openingBalance(OpeningBalanceRequest request);

    /**
     * Set or clear the optional reorder-level indicator on an on-hand row addressed by uid.
     * Gate: STOCK.ADJUST.
     */
    StockOnHandDto setReorderLevel(String uid, SetReorderLevelRequest request);

    /**
     * Paged on-hand list for the caller's active branch. Results carry derived negative/low flags.
     * Scope (company + branch) comes from the request context. When {@code q} is non-blank, results
     * are filtered to products whose code/name matches (case-insensitive contains), within scope.
     * Gate: STOCK.VIEW.
     */
    Page<StockOnHandDto> listOnHand(String q, Pageable pageable);

    /**
     * Paged movement ledger for a product (by uid) at the caller's active branch (FR-STOCK-11).
     * Gate: STOCK.VIEW.
     */
    Page<StockMovementDto> listMovements(String productUid, Pageable pageable);
}
