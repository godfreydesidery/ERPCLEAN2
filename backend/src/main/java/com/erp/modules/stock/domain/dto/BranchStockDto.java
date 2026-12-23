package com.erp.modules.stock.domain.dto;

import java.util.List;

/**
 * One item's stock in every branch the caller may read (G-51 / PSL-03) — what a salesperson checks
 * while quoting or selling: "we have none here, but Arusha has 40".
 *
 * <p>The branches listed follow the report branch rule ({@code BranchReadGuard}): a caller with a
 * company-wide grant (or root) sees every active branch; a branch-limited caller sees only the
 * branches they are assigned to. Nothing here widens that.
 *
 * @param stockable false for a service or other non-stocked item; the quantities are then
 *                  meaningless rather than zero, and the screen says so
 * @param rows      one row per readable active branch, by name — a branch holding none of the item
 *                  is listed with zero, which is itself the answer
 */
public record BranchStockDto(
        String productUid,
        String productCode,
        String productName,
        String unitName,
        boolean stockable,
        List<BranchStockRowDto> rows) {
}
