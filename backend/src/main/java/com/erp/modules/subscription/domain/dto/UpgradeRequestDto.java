package com.erp.modules.subscription.domain.dto;

import java.time.Instant;

/** An upgrade request (ADR-0075 D-6). */
public record UpgradeRequestDto(
        String uid,
        String organisationUid,
        String organisationName,
        String moduleCode,
        String moduleName,
        String note,
        String status,
        String requestedBy,
        Instant createdAt,
        String handledBy,
        Instant handledAt,
        String handledNote) {
}
