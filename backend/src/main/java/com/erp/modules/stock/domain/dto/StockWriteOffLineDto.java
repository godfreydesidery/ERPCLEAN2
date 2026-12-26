package com.erp.modules.stock.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record StockWriteOffLineDto(
        String uid, String productUid, String productCode, String productName, String unitName,
        String batchUid, String lotNumber, LocalDate expiryDate, BigDecimal quantity,
        BigDecimal unitCost, BigDecimal value) {
}
