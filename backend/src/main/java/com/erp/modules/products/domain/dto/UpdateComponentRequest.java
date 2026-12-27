package com.erp.modules.products.domain.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/** Changes one recipe line in place (ADR-0085 B-3). A null yield is left as it is. */
public record UpdateComponentRequest(
        @NotNull @DecimalMin(value = "0.000001", message = "Quantity must be greater than zero.")
        BigDecimal quantity,
        @DecimalMin(value = "0.01", message = "The yield must be above 0 percent.")
        @DecimalMax(value = "100", message = "The yield cannot be more than 100 percent.")
        BigDecimal yieldPercent
) {
}
