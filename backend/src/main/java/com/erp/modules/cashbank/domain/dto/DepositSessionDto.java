package com.erp.modules.cashbank.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** A closed shift, as the bank deposit screen shows it (ADR-0084 A-10). */
public record DepositSessionDto(
        String uid,
        String sessionNumber,
        String tillName,
        String cashierName,
        Instant closedAt,
        BigDecimal countedCashAmount,
        BigDecimal safeDropTotal
) {}
