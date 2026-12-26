package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * A shift's vouchers and points (ADR-0086), apart from the money taken for goods: vouchers sold by
 * how they were paid (not sales), money handed back for cancelled ones, and what paid for sales.
 */
public record SessionVouchersDto(
        List<TenderSubtotalDto> sold,
        BigDecimal cancelledCash,
        BigDecimal used,
        BigDecimal pointsUsed) {

    public static final SessionVouchersDto NONE = new SessionVouchersDto(
            List.of(), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
}
