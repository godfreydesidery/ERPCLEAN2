package com.erp.modules.products.domain.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/** Request DTO to add a component to a composed product (FR-PROD-14). */
public record AddComponentRequest(
        @NotBlank String componentProductUid,
        @NotNull @DecimalMin(value = "0.000001", message = "Quantity must be greater than zero.")
        BigDecimal quantity,
        /** ADR-0085 B-3: what is left after trimming, in percent; null = 100, nothing lost. */
        @DecimalMin(value = "0.01", message = "The yield must be above 0 percent.")
        @DecimalMax(value = "100", message = "The yield cannot be more than 100 percent.")
        BigDecimal yieldPercent
) {

    /** Back-compatible form predating {@code yieldPercent}. */
    public AddComponentRequest(String componentProductUid, BigDecimal quantity) {
        this(componentProductUid, quantity, null);
    }
}
