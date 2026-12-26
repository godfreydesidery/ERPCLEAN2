package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.RestaurantDepositEntryType;
import com.erp.modules.sales.domain.enums.TenderType;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * One event on a booking's deposit (ADR-0085 C-2). {@code returned} is true on a USED row whose
 * sale was voided: the money is held again.
 */
public record RestaurantDepositDto(
        String uid,
        RestaurantDepositEntryType entryType,
        TenderType tenderType,
        BigDecimal amount,
        String currency,
        String reference,
        String reason,
        Instant createdAt,
        String createdByName,
        boolean returned
) {}
