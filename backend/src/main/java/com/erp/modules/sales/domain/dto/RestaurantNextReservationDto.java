package com.erp.modules.sales.domain.dto;

import java.time.Instant;

/** The booking a table is about to serve (ADR-0085 C-1): shown on the floor as RESERVED. */
public record RestaurantNextReservationDto(
        String uid,
        String guestName,
        Short partySize,
        Instant reservedFrom
) {}
