package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/** Cash added to a till's drawer from its safe during a shift (ADR-0084 A-3). */
public record PosTopUpDto(
        Long id,
        String uid,
        Long posSessionId,
        BigDecimal amount,
        String note,
        String safeAccountName,
        String approvedByName,
        String recordedAt,
        Long recordedBy,
        String recordedByName,
        String journalEntryUid
) {}
