package com.erp.modules.pharmacy.domain.dto;

import java.math.BigDecimal;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Record a count. witnessUid comes from verify-authority with PHARMACY.CONTROLLED.WITNESS. */
public record SaveControlledCheckRequestDto(
        @NotBlank @Size(max = 26) String productUid,
        @NotBlank @Size(max = 26) String locationUid,
        @Size(max = 60) String lotNumber,
        @NotNull @DecimalMin("0") BigDecimal countedQty,
        @Size(max = 500) String note,
        @NotBlank @Size(max = 26) String witnessUid) {
}
