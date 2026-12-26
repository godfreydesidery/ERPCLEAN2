package com.erp.modules.stock.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * A batch made in the kitchen (ADR-0085 B-4). Quantities are in base units. No branch = the
 * caller's; no location = the branch's default; no lines = what the recipe says. A line of 0 means
 * the ingredient was not used.
 */
public record KitchenBatchRequest(
        String branchUid,
        String locationUid,
        @NotBlank String productUid,
        @NotNull @DecimalMin(value = "0.000001", message = "Quantity must be greater than zero.")
        BigDecimal quantity,
        @Size(max = 200) List<@Valid @NotNull Line> lines,
        @Size(max = 60) String lotNumber,
        LocalDate expiryDate,
        @Size(max = 255) String note,
        @Size(max = 64) String idempotencyKey) {

    public record Line(
            @NotBlank String productUid,
            @NotNull @DecimalMin(value = "0", message = "Quantity cannot be negative.")
            BigDecimal quantity) {
    }
}
