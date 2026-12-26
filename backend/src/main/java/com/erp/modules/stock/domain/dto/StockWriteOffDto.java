package com.erp.modules.stock.domain.dto;

import com.erp.modules.stock.domain.enums.ClaimStatus;
import com.erp.modules.stock.domain.enums.WriteOffReason;
import com.erp.modules.stock.domain.enums.WriteOffStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** A write-off. Values are null until it is posted, and for callers who may not see cost. */
public record StockWriteOffDto(
        String uid, String number, WriteOffStatus status, WriteOffReason reason, String note,
        String branchName, String locationUid, String locationName,
        Instant createdAt, String createdByName, String submittedByName,
        /** The caller submitted it, so may not decide it. */
        boolean submittedByMe,
        String decidedByName, Instant decidedAt, String decisionNote,
        String claimSupplierUid, String claimSupplierName, ClaimStatus claimStatus,
        String claimReference, BigDecimal totalValue, List<StockWriteOffLineDto> lines) {
}
