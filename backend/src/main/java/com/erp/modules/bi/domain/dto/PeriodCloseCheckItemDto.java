package com.erp.modules.bi.domain.dto;

import com.erp.modules.bi.domain.enums.CloseCheckSeverity;

/**
 * One line of the period-close pre-check (G-32 / INT-G26 / F-05). {@code code} is stable for the
 * client; {@code message} is a user-safe sentence; {@code count} is the number of items found
 * (0 when the check is a yes/no).
 */
public record PeriodCloseCheckItemDto(
        String code,
        CloseCheckSeverity severity,
        String message,
        long count
) {}
