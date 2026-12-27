package com.erp.modules.pharmacy.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** A shelf count against the register, by two people. */
public record ControlledCheckDto(
        String uid,
        Instant createdAt,
        String productUid,
        String productName,
        String locationName,
        String lotNumber,
        BigDecimal bookQty,
        BigDecimal countedQty,
        BigDecimal difference,
        String note,
        String countedByName,
        String witnessedByName) {
}
