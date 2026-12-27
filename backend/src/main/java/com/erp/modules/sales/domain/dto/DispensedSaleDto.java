package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** The goods of a sale as the dispensing rules see them (ADR-0087). */
public record DispensedSaleDto(
        Long companyId,
        Long branchId,
        Long invoiceId,
        String invoiceUid,
        Instant soldAt,
        List<Line> lines) {

    public record Line(Long invoiceLineId, Long productId, String productName,
                       BigDecimal qtyInBase) {
    }

    /** Goods coming back on a till return. */
    public record Returned(Long invoiceLineId, BigDecimal qtyInBase) {
    }
}
