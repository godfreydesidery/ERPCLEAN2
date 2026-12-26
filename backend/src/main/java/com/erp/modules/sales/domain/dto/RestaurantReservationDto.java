package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.RestaurantReservationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * A table booking (ADR-0085 C-1). {@code depositHeld} is what the guests have paid ahead and not
 * yet used, been given back or lost; {@code currency} is the company's own.
 */
public record RestaurantReservationDto(
        String uid,
        String number,
        String guestName,
        String guestPhone,
        Short partySize,
        Instant reservedFrom,
        Instant reservedUntil,
        List<Table> tables,
        String note,
        RestaurantReservationStatus status,
        String orderUid,
        BigDecimal depositHeld,
        String currency,
        List<RestaurantDepositDto> deposits,
        String cancelReason
) {
    public record Table(String uid, String name) {}
}
