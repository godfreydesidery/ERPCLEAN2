package com.erp.modules.stock.domain.dto;

import com.erp.modules.stock.domain.enums.StockCountStatus;
import com.erp.modules.stock.domain.enums.StockCountType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Response DTO for a stock count document (ADR-0028 D-6).
 */
public record StockCountDto(
        Long id,
        String uid,
        Long companyId,
        Long branchId,
        String countNumber,
        StockCountStatus status,
        StockCountType countType,
        Long locationId,
        LocalDate countDate,
        Instant frozenAt,
        Instant postedAt,
        Instant cancelledAt,
        String varianceGlEntryUid,
        String notes,
        List<StockCountLineDto> lines,
        /**
         * Additive: true when this caller may not post counts, so the lines carry no system
         * quantity, variance or cost (blind count — the counter must not be able to copy the book
         * figure, and cost is for whoever approves the variance).
         */
        boolean valuesHidden,
        /** Additive: how many lines the count has. The list sends no {@code lines}, only this. */
        int lineCount
) {}
