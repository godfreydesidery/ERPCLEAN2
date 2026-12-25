package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/**
 * One sales-order line still owed to the customer (PSL-09). Quantities are in the product's base
 * unit ({@code unitLabel}).
 *
 * @param outstandingQty ordered − delivered
 * @param onHandQty      stock on hand at the order's branch now (all locations; before other
 *                       orders' reservations) — a hint whether the backorder can ship today
 * @param ageDays        whole days since the order date
 */
public record BackorderRowDto(
        String     orderNumber,
        String     orderUid,
        String     orderDate,
        String     requestedDate,
        String     status,
        String     customerCode,
        String     customerName,
        String     branchName,
        String     productCode,
        String     productName,
        String     unitLabel,
        BigDecimal orderedQty,
        BigDecimal deliveredQty,
        BigDecimal outstandingQty,
        BigDecimal onHandQty,
        long       ageDays
) {}
