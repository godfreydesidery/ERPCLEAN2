package com.erp.modules.bi.domain.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * The period-close pre-check (G-32): the warnings shown before a fiscal period is closed.
 * {@code warnings} is how many items are WARNING; any WARNING blocks the close unless the user
 * chooses "Close anyway" with a reason (owner ruling 2026-12-23).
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
