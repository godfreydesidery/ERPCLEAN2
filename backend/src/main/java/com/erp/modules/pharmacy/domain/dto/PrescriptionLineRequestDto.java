package com.erp.modules.pharmacy.domain.dto;

import java.math.BigDecimal;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** One line of a prescription; qtyInBase is for one supply, repeats not included. */
public record PrescriptionLineRequestDto(
        @NotBlank @Size(max = 26) String productUid,
        @Size(max = 255) String directions,
        @NotNull @DecimalMin("0.000001") BigDecimal qtyInBase,
        Boolean allowEqual) {
}
