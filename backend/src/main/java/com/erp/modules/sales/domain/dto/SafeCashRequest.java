package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** Cash moved between a till's drawer and its safe: a safe drop or a float top-up (ADR-0084). */
public record SafeCashRequest(
        @NotNull @DecimalMin("0.01") @Digits(integer = 15, fraction = 4) BigDecimal amount,
        @Size(max = 255) String note,
        @Size(max = 26, message = "The approval reference is not valid.") String authorisedByUid
) {}
