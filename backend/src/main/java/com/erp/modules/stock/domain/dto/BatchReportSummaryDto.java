package com.erp.modules.stock.domain.dto;

import java.math.BigDecimal;

/** How many batches are near expiry or expired, and what they are worth. */
public record BatchReportSummaryDto(
        int nearQtyCount, BigDecimal nearValue, int expiredCount, BigDecimal expiredValue) {
}
