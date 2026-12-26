package com.erp.modules.stock.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Gives a batch to stock that has none (ADR-0083). {@code quantity} is in base units; without
 * {@code locationUid} it is the active branch's default location.
 */
public record AssignBatchRequest(
        @NotBlank String productUid,
        String locationUid,
        @NotBlank @Size(max = 60) String lotNumber,
        LocalDate manufactureDate,
        LocalDate expiryDate,
        @NotNull @Positive BigDecimal quantity,
        @Size(max = 500) String note
) {
}
