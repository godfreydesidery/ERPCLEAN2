package com.erp.modules.stock.domain.dto;

import com.erp.modules.stock.domain.enums.AdjustmentReason;
import com.erp.modules.stock.domain.enums.MovementType;
import com.erp.modules.stock.domain.enums.StockMovementReportMode;
import java.time.LocalDate;

/**
 * The query knobs of the period Stock Movement report (K9), carried as one value so the
 * read and export paths cannot drift apart and neither signature grows past readability.
 *
 * @param fromDate   inclusive period start
 * @param toDate     inclusive period end
 * @param mode       SUMMARY (per product) or DETAIL (per movement); {@code null} means SUMMARY
 * @param branchUid  optional branch narrowing; {@code null}/blank means every branch in the company
 * @param productUid optional product narrowing; {@code null}/blank means every product
 * @param movementType optional (B-26): DETAIL rows of this movement type only
 * @param reason       optional (B-26): DETAIL rows with this adjustment reason only
 * @param userUid      optional (B-26): DETAIL rows posted by this user only
 *
 * <p>The three B-26 filters narrow the rows LISTED in DETAIL mode, never the balances: opening,
 * the running balance and closing still count every movement, so a filtered register (e.g. the
 * adjustment register) shows each adjustment against the product's true on-hand. SUMMARY mode
 * ignores them — a per-product roll-forward of only some movement types would not add up.
 */
public record StockMovementReportFiltersDto(
        LocalDate               fromDate,
        LocalDate               toDate,
        StockMovementReportMode mode,
        String                  branchUid,
        String                  productUid,
        MovementType            movementType,
        AdjustmentReason        reason,
        String                  userUid) {

    /** The original five knobs, no row filters. */
    public StockMovementReportFiltersDto(LocalDate fromDate, LocalDate toDate,
                                         StockMovementReportMode mode, String branchUid,
                                         String productUid) {
        this(fromDate, toDate, mode, branchUid, productUid, null, null, null);
    }

    /** True when any B-26 row filter is set. */
    public boolean hasRowFilters() {
        return movementType != null || reason != null || (userUid != null && !userUid.isBlank());
    }
}
