package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * Makes or changes a table booking (ADR-0085 C-1). A change sends every field again; its branch
 * cannot change, so {@code branchUid} is read only when the booking is made. No tables = the table
 * is chosen when the guests arrive.
 */
public record RestaurantReservationRequest(
        @Size(max = 26) String branchUid,
        @NotBlank @Size(max = 120) String guestName,
        @Size(max = 30) String guestPhone,
        @NotNull @Min(1) @Max(999) Short partySize,
        @NotNull Instant reservedFrom,
        @NotNull Instant reservedUntil,
        @Size(max = 50) List<@NotBlank String> tableUids,
        @Size(max = 255) String note
) {}
