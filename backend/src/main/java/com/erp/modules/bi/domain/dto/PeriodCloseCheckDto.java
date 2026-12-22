package com.erp.modules.bi.domain.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * The period-close pre-check (G-32): advisory warnings shown before a fiscal period is closed.
 * Read-only and never blocking — {@code warnings} is how many items are WARNING.
 */
public record PeriodCloseCheckDto(
        String periodUid,
        LocalDate startDate,
        LocalDate endDate,
        List<PeriodCloseCheckItemDto> items,
        int warnings
) {
    public PeriodCloseCheckDto {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
