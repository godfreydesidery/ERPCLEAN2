package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.Size;

/**
 * Seats a booking (ADR-0085 C-1): opens its DINE_IN order. {@code tableUid} absent = the booking's
 * first table. {@code waiterUid} as in {@link CreateRestaurantOrderRequest}.
 */
public record SeatReservationRequest(
        @Size(max = 26) String tableUid,
        @Size(max = 26) String waiterUid
) {}
