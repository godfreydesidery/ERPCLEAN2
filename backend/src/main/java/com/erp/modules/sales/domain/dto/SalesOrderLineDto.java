package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.entity.SalesOrderLine;
import java.math.BigDecimal;
import java.time.LocalDate;

public record SalesOrderLineDto(
        Long id,
        String uid,
        short lineNo,
        Long productId,
        String productCode,
        String productName,
        Long unitId,
        String unitName,
        BigDecimal qtyOrdered,
        BigDecimal qtyOrderedBase,
        BigDecimal qtyFulfilledBase,
        BigDecimal qtyInvoicedBase,
        BigDecimal qtyReservedBase,
        BigDecimal openQtyBase,
        BigDecimal listPriceAmount,
        BigDecimal unitPriceAmount,
        boolean priceOverridden,
        BigDecimal lineDiscountAmount,
        BigDecimal lineDiscountPercent,
        String discountReason,
        LocalDate requestedDate,
        String vatStatus,
        BigDecimal vatRate,
        BigDecimal netAmount,
        BigDecimal vatAmount,
        BigDecimal grossAmount,
        boolean priceInclusive,
        String currency,
        /** ADR-0078: a delivery of this line must name an IMEI / serial number for each unit. */
        boolean serialTracked
) {
    /** This line, saying whether its product is tracked by IMEI / serial number. */
    public SalesOrderLineDto withSerialTracked(boolean tracked) {
        return new SalesOrderLineDto(id, uid, lineNo, productId, productCode, productName, unitId,
                unitName, qtyOrdered, qtyOrderedBase, qtyFulfilledBase, qtyInvoicedBase,
                qtyReservedBase, openQtyBase, listPriceAmount, unitPriceAmount, priceOverridden,
                lineDiscountAmount, lineDiscountPercent, discountReason, requestedDate, vatStatus,
                vatRate, netAmount, vatAmount, grossAmount, priceInclusive, currency, tracked);
    }

    public static SalesOrderLineDto from(SalesOrderLine l) {
        return new SalesOrderLineDto(
                l.getId(), l.getUid(), l.getLineNo(),
                l.getProductId(), l.getProductCode(), l.getProductName(),
                l.getUnitId(), l.getUnitName(),
                l.getQtyOrdered(), l.getQtyOrderedBase(),
                l.getQtyFulfilledBase(), l.getQtyInvoicedBase(), l.getQtyReservedBase(),
                l.openQtyBase(),
                l.getListPriceAmount(), l.getUnitPriceAmount(),
                l.isPriceOverridden(),
                l.getLineDiscountAmount(), l.getLineDiscountPercent(),
                l.getDiscountReason(), l.getRequestedDate(),
                l.getVatStatus() != null ? l.getVatStatus().name() : null,
                l.getVatRate(),
                l.getNetAmount(), l.getVatAmount(), l.getGrossAmount(),
                l.isPriceInclusive(),
                l.getCurrency().value(),
                false);
    }
}
