package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** One movement of a customer's points; {@code points} is signed. */
public record PointEntryDto(
        String uid,
        String entryType,
        int points,
        BigDecimal amount,
        String currency,
        String invoiceUid,
        String reason,
        Instant createdAt) {}
