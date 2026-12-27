package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.TenderType;
import java.math.BigDecimal;
import java.time.Instant;

/** One tip on an order (ADR-0085 A-5). A voided tip stays listed and counts for nothing. */
public record RestaurantTipDto(
        String uid,
        String orderUid,
        String orderNumber,
        String waiterUid,
        String waiterName,
        TenderType tenderType,
        BigDecimal amount,
        String currency,
        String reference,
        Instant takenAt,
        String takenByName,
        boolean voided,
        String voidReason
) {}
