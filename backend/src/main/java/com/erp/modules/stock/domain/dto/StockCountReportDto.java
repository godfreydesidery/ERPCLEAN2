package com.erp.modules.stock.domain.dto;

import com.erp.modules.stock.domain.enums.StockCountStatus;
import com.erp.modules.stock.domain.enums.StockCountType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * A stock count as a printable report: the count's head with display names, and its lines.
 *
 * <p>{@code valuesHidden} follows the same blind-count rule as {@link StockCountDto}: when true the
 * lines carry no system quantity, variance or cost, and the report prints the count sheet only.
 */
public record StockCountReportDto(
        String countNumber,
        StockCountStatus status,
        StockCountType countType,
        LocalDate countDate,
        String branchName,
        String locationLabel,
        String createdByName,
        Instant createdAt,
        Instant postedAt,
        String postedByName,
        String notes,
        String currency,
        boolean valuesHidden,
        List<StockCountLineDto> lines
) {}
