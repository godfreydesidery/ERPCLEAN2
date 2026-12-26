package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** A batch the user picked for a sale line, and how much of it, in base units (ADR-0083). */
public record LineBatchRequest(
        @NotBlank @Size(max = 60) String lotNumber,
        @NotNull @Positive BigDecimal quantity
) {
}
