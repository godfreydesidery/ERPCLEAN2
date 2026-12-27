package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.TenderType;
import java.math.BigDecimal;
import java.util.List;

/**
 * What the cashier counted for one payment type at close (ADR-0084 A-5).
 *
 * @param systemAmount what the system had at that moment; null for a caller who may not see it
 */
public record PosSessionCountDto(
        TenderType tenderType,
        BigDecimal amount,
        BigDecimal systemAmount,
        List<Denomination> denominations
) {
    public record Denomination(BigDecimal value, Integer quantity) {}

    public PosSessionCountDto withoutSystemAmount() {
        return new PosSessionCountDto(tenderType, amount, null, denominations);
    }

    public static List<PosSessionCountDto> blind(List<PosSessionCountDto> counts) {
        return counts == null ? null
                : counts.stream().map(PosSessionCountDto::withoutSystemAmount).toList();
    }
}
