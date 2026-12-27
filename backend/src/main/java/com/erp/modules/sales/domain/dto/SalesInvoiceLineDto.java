package com.erp.modules.sales.domain.dto;

import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.sales.domain.entity.SalesInvoiceLine;
import java.math.BigDecimal;
import java.util.List;

/**
 * Response DTO for a SalesInvoiceLine (ADR-0008 D-12).
 * Snapshot fields (productCode, productName, unitName, listPrice, vatRate) are shown as stored.
 */
public record SalesInvoiceLineDto(
        Long id,
        String uid,
        Long invoiceId,
        Long companyId,
        Long branchId,
        short lineNo,
        Long productId,
        String productCode,
        String productName,
        Long unitId,
        String unitName,
        BigDecimal quantity,
        BigDecimal qtyInBase,
        /** What the caller entered before weighed-goods scale-step rounding; null if never rounded. */
        BigDecimal requestedQuantity,
        BigDecimal listPriceAmount,
        BigDecimal unitPriceAmount,
        boolean priceOverridden,
        Long overriddenBy,
        BigDecimal lineDiscountAmount,
        BigDecimal lineDiscountPercent,
        VatStatus vatStatus,
        BigDecimal vatRate,
        BigDecimal netAmount,
        BigDecimal vatAmount,
        BigDecimal grossAmount,
        boolean priceInclusive,
        String currency,
        String createdAt,
        Long createdBy,
        // ADR-0072: quantity of this sold line already returned (in this line's unit); 0 when none.
        // Remaining returnable = quantity - qtyReturned. Additive.
        BigDecimal qtyReturned,
        // ADR-0078: the product is tracked by IMEI / serial number, so the line needs one per unit.
        boolean serialTracked,
        /** The units on this line and their warranty; empty for any other product. */
        List<SoldSerialDto> serials,
        // ADR-0083: the batches sold on the line; empty when none (or not decided yet on a draft).
        List<SaleLineBatchDto> batches,
        // ADR-0086: the offer on the line and its part of lineDiscountAmount; null when none.
        Long promotionId,
        String promotionName,
        BigDecimal promotionDiscountAmount
) {

    /** This line with the batches sold on it. */
    public SalesInvoiceLineDto withBatches(List<SaleLineBatchDto> sold) {
        return new SalesInvoiceLineDto(id, uid, invoiceId, companyId, branchId, lineNo, productId,
                productCode, productName, unitId, unitName, quantity, qtyInBase, requestedQuantity,
                listPriceAmount, unitPriceAmount, priceOverridden, overriddenBy, lineDiscountAmount,
                lineDiscountPercent, vatStatus, vatRate, netAmount, vatAmount, grossAmount,
                priceInclusive, currency, createdAt, createdBy, qtyReturned, serialTracked, serials, sold,
                promotionId, promotionName, promotionDiscountAmount);
    }

    /** ADR-0078: this line with its units filled in. */
    public SalesInvoiceLineDto withSerials(boolean tracked, List<SoldSerialDto> units) {
        return new SalesInvoiceLineDto(id, uid, invoiceId, companyId, branchId, lineNo, productId,
                productCode, productName, unitId, unitName, quantity, qtyInBase, requestedQuantity,
                listPriceAmount, unitPriceAmount, priceOverridden, overriddenBy, lineDiscountAmount,
                lineDiscountPercent, vatStatus, vatRate, netAmount, vatAmount, grossAmount,
                priceInclusive, currency, createdAt, createdBy, qtyReturned, tracked, units,
                batches, promotionId, promotionName, promotionDiscountAmount);
    }

    /** ADR-0072: this line with how much of it has been returned filled in. */
    public SalesInvoiceLineDto withQtyReturned(BigDecimal returned) {
        return new SalesInvoiceLineDto(id, uid, invoiceId, companyId, branchId, lineNo, productId,
                productCode, productName, unitId, unitName, quantity, qtyInBase, requestedQuantity,
                listPriceAmount, unitPriceAmount, priceOverridden, overriddenBy, lineDiscountAmount,
                lineDiscountPercent, vatStatus, vatRate, netAmount, vatAmount, grossAmount,
                priceInclusive, currency, createdAt, createdBy,
                returned == null ? BigDecimal.ZERO : returned, serialTracked, serials, batches,
                promotionId, promotionName, promotionDiscountAmount);
    }

    public static SalesInvoiceLineDto from(SalesInvoiceLine l) {
        return new SalesInvoiceLineDto(
                l.getId(),
                l.getUid(),
                l.getInvoice().getId(),
                l.getCompanyId(),
                l.getBranchId(),
                l.getLineNo(),
                l.getProductId(),
                l.getProductCode(),
                l.getProductName(),
                l.getUnitId(),
                l.getUnitName(),
                l.getQuantity(),
                l.getQtyInBase(),
                l.getRequestedQuantity(),
                l.getListPriceAmount(),
                l.getUnitPriceAmount(),
                l.isPriceOverridden(),
                l.getOverriddenBy(),
                l.getLineDiscountAmount(),
                l.getLineDiscountPercent(),
                l.getVatStatus(),
                l.getVatRate(),
                l.getNetAmount(),
                l.getVatAmount(),
                l.getGrossAmount(),
                l.isPriceInclusive(),
                l.getCurrency().value(),
                l.getCreatedAt() != null ? l.getCreatedAt().toString() : null,
                l.getCreatedBy(),
                BigDecimal.ZERO,
                false,
                List.of(),
                List.of(),
                l.getPromotionId(),
                l.getPromotionName(),
                l.getPromotionDiscountAmount()
        );
    }
}
