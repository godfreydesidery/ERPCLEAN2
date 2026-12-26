package com.erp.modules.stock.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One batch in stock; {@code status} is OK, NEAR or EXPIRED. */
public record BatchReportRowDto(
        String batchUid, String productUid, String productCode, String productName,
        String branchName, String locationName, String lotNumber, LocalDate manufactureDate,
        LocalDate expiryDate, Integer daysLeft, BigDecimal qty, String unitName,
        BigDecimal unitCost, BigDecimal value, String status) {
}
