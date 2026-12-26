package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.RestaurantDeliveryStatus;
import java.math.BigDecimal;
import java.time.Instant;

/** The delivery side of a DELIVERY order (ADR-0085 C-4). */
public record RestaurantDeliveryDto(
        String phone,
        String address,
        BigDecimal feeAmount,
        String riderUid,
        String riderName,
        RestaurantDeliveryStatus status,
        Instant sentOutAt,
        Instant deliveredAt,
        Instant returnedAt,
        String returnReason
) {}
