package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/**
 * One confirmed delivery line with quantity not yet invoiced (S-02). Quantities are in the
 * product's base unit ({@code unitLabel}), the unit the delivery counters are kept in.
 *
 * @param uninvoicedQty delivered − invoiced: exactly what "Invoice this delivery" would bill
 * @param returnedQty   returned against the line since (shown for context; not netted, because the
 *                      invoice step does not net it either)
 * @param ageDays       whole days since the delivery date
 */
public record DeliveredNotInvoicedRowDto(
        String     deliveryNumber,
        String     deliveryUid,
        String     deliveryDate,
        String     orderNumber,
        String     orderUid,
        String     customerCode,
        String     customerName,
        String     branchName,
        String     productCode,
        String     productName,
        String     unitLabel,
        BigDecimal deliveredQty,
        BigDecimal invoicedQty,
        BigDecimal returnedQty,
        BigDecimal uninvoicedQty,
        long       ageDays
) {}
