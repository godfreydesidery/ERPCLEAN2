package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.StockBatchDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Lot/batch tracking operations (ADR-0028 D-7, FR-INVD-18..22).
 *
 * <p>Batch records are created on goods receipt and decremented by FEFO on issue.
 * This service does NOT drive stock movements — the upstream receipt/issue services do.
 * It only maintains the {@code stock_batches} integrity invariant (BR-INVD-10).
 */
public interface StockBatchService {

    /** The longest batch number that can be kept. */
    int MAX_LOT_LENGTH = 60;

    /** Why this batch number cannot be kept, in words for the user; empty when it can. */
    static Optional<String> lotProblem(String lotNumber) {
        if (lotNumber == null || lotNumber.isBlank()) {
            return Optional.of("The lot number is missing.");
        }
        return lotNumber.trim().length() > MAX_LOT_LENGTH
                ? Optional.of("The lot number is longer than " + MAX_LOT_LENGTH + " characters.")
                : Optional.empty();
    }

    /**
     * Record a lot receipt: find-or-create the batch row and apply the positive quantity delta.
     * Called by the GoodsReceipt handler after the primary stock movement.
     *
     * @param companyId       tenant
     * @param branchId        branch
     * @param locationId      receiving location
     * @param productId       product
     * @param lotNumber       lot/batch number (NOT NULL for lot-tracked products)
     * @param manufactureDate optional manufacture date
     * @param expiryDate      optional expiry date (used for FEFO ordering)
     * @param qty             positive received quantity
     * @param actorId         user performing the action
     * @param movementUid the stock movement that carried the units (ADR-0083)
     * @return DTO of the updated/created batch row
     */
    StockBatchDto receiveQty(Long companyId, Long branchId, Long locationId, Long productId,
                              String lotNumber, LocalDate manufactureDate, LocalDate expiryDate,
                              BigDecimal qty, Long actorId, String movementUid);

    /**
     * Reverse a prior lot receipt (D-2 — Goods Receipt void symmetry): finds the existing batch row
     * by its natural key and applies the negated quantity delta. Never creates a batch row that does
     * not already exist — if the lot is not found, logs a WARN and returns {@code null} (the qty/GL
     * reversal must never be poisoned by a missing/pre-V76 batch row).
     *
     * @param companyId  tenant
     * @param branchId   branch
     * @param locationId the location the original receipt used
     * @param productId  product
     * @param lotNumber  lot/batch number (natural key component; use the same "UNTRACKED" sentinel
     *                   convention as the forward path when the original receipt had none)
     * @param qty        positive quantity to reverse (the delta applied is {@code qty.negate()})
     * @param actorId    user performing the action (nullable — SYSTEM)
     * @param movementUid the stock movement that carried the units (ADR-0083)
     * @return DTO of the updated batch row, or {@code null} if no matching batch was found
     */
    StockBatchDto reverseReceiptQty(Long companyId, Long branchId, Long locationId, Long productId,
                                     String lotNumber, BigDecimal qty, Long actorId,
                                     String movementUid);

    /**
     * Look up a batch by uid.
     */
    StockBatchDto getByUid(String uid);

    /**
     * Paged list of batches at a location for a product.
     */
    Page<StockBatchDto> listAtLocation(Long companyId, Long locationId, Long productId,
                                        Pageable pageable);

    /**
     * Expiry report: batches expiring on or before the horizon date with qty > 0.
     *
     * @param companyId tenant
     * @param horizon   cut-off date (inclusive)
     */
    Page<StockBatchDto> listExpiring(Long companyId, LocalDate horizon, Pageable pageable);
}
