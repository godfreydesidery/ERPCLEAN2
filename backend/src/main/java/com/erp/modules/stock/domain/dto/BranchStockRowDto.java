package com.erp.modules.stock.domain.dto;

import java.math.BigDecimal;

/**
 * One branch's stock of one item, in the item's base unit.
 *
 * @param onHand    across the branch's locations, excluding its in-transit location
 * @param reserved  held for open sales orders
 * @param available {@code onHand − reserved}; may be negative where the branch allows it
 * @param inTransit dispatched to the branch on transfers not yet received
 * @param current   true for the branch the caller is working in (the session's active branch)
 */
public record BranchStockRowDto(
        String branchUid,
        String branchCode,
        String branchName,
        BigDecimal onHand,
        BigDecimal reserved,
        BigDecimal available,
        BigDecimal inTransit,
        boolean current) {
}
