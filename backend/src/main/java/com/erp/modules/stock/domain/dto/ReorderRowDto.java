package com.erp.modules.stock.domain.dto;

import java.math.BigDecimal;

/**
 * One stock line at or below its reorder level.
 *
 * <p>The reorder level is set per on-hand line (product × branch × location), so that is the
 * grain here: a product short in two stores prints twice.
 *
 * @param shortfall           reorder level − on hand (how far below the trigger it is)
 * @param suggestedOrderQty   up to the maximum level when one is set (max − on hand), else the
 *                            product's standard reorder quantity, else the shortfall — never less
 *                            than the shortfall
 * @param lastCost            unit cost of the most recent goods receipt of the product anywhere in
 *                            the company; null when hidden (see {@link ReorderReportDto#costVisible})
 *                            or when the product has never been received
 * @param estimatedOrderValue suggested qty × last cost; null whenever last cost is
 * @param branchUid           the branch the line belongs to — where a purchase order or transfer
 *                            raised from this line must deliver
 * @param locationUid         the line's own location, the destination of a transfer raised from it
 * @param unitUid             the product's base unit, the unit every quantity on the line is in
 * @param lastSupplierUid     supplier of the product's most recent received goods receipt anywhere
 *                            in the company (G-51) — the fallback when no preferred supplier is set;
 *                            null when it was never received
 * @param lastSupplierName    that supplier's display name
 *
 * <p><b>Velocity suggestion (G-51).</b> The fields below are figures for the product in the whole
 * BRANCH, not for this one location, so they are carried on ONE row per product and branch (the
 * default location's row when it is listed, else the first by location code) and are null on the
 * others — adding up rows can then never count a branch's demand twice.
 *
 * @param avgDailySales        net quantity sold in the branch over the window ÷ window days
 * @param leadTimeDays         lead time used: the request's override, else the product's, else the
 *                             supplier's (preferred, then last), else 0
 * @param coverDays            lead time + buffer days — how many days of sales the order must cover
 * @param branchOnHand         on hand in the branch across its locations, excluding the in-transit one
 * @param onOrder              still to be received on ORDERED / PARTIALLY_RECEIVED purchase orders
 *                             of the branch (base units)
 * @param inTransit            dispatched to the branch on transfers not yet received (base units)
 * @param velocitySuggestedQty {@code avgDailySales × coverDays − branchOnHand − onOrder − inTransit},
 *                             rounded UP to a whole unit, never below zero
 */
public record ReorderRowDto(
        String productUid,
        String productCode,
        String productName,
        String unitName,
        String branchName,
        String locationCode,
        String locationName,
        BigDecimal onHand,
        BigDecimal reorderLevel,
        BigDecimal maxQty,
        BigDecimal shortfall,
        BigDecimal suggestedOrderQty,
        String supplierUid,
        String supplierName,
        BigDecimal lastCost,
        BigDecimal estimatedOrderValue,
        String branchUid,
        String locationUid,
        String unitUid,
        String lastSupplierUid,
        String lastSupplierName,
        BigDecimal avgDailySales,
        Integer leadTimeDays,
        Integer coverDays,
        BigDecimal branchOnHand,
        BigDecimal onOrder,
        BigDecimal inTransit,
        BigDecimal velocitySuggestedQty) {
}
