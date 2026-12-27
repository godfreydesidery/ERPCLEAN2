package com.erp.modules.stock.domain.dto;

import com.erp.modules.stock.domain.enums.KitchenBatchStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** A kitchen batch. Costs are null for callers who may not see cost; the list leaves lines empty. */
public record KitchenBatchDto(String uid, String number, String branchUid, String branchName,
                              String locationUid, String locationName, String productUid,
                              String productName, String unitName, BigDecimal quantity,
                              BigDecimal unitCost, BigDecimal totalCost, String lotNumber,
                              LocalDate expiryDate, String note, KitchenBatchStatus status,
                              Instant createdAt, String createdByName, Instant reversedAt,
                              String reversedByName, String reverseReason, List<Line> lines) {

    public record Line(String productUid, String productName, String unitName,
                       BigDecimal plannedQuantity, BigDecimal quantity, BigDecimal unitCost,
                       BigDecimal value) {
    }
}
