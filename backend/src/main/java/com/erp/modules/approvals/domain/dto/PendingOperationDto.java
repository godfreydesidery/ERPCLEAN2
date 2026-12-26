package com.erp.modules.approvals.domain.dto;

import com.erp.modules.approvals.domain.enums.ApprovalRequestStatus;
import com.erp.modules.approvals.domain.enums.PendingOperationStatus;
import com.erp.modules.approvals.domain.enums.PendingOperationType;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.Instant;

/** A payment or journal waiting for approval, or what became of it (ADR-0084 B-1). */
public record PendingOperationDto(
        String uid,
        PendingOperationType documentType,
        String summary,
        BigDecimal amount,
        String currency,
        PendingOperationStatus status,
        ApprovalRequestStatus approvalStatus,
        String approvalRequestUid,
        String createdByName,
        Instant createdAt,
        String postedUid,
        String postedByName,
        Instant postedAt,
        JsonNode payload
) {}
