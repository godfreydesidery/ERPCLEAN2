package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Keeps the deposit of guests who never came (ADR-0085 C-2). */
public record KeepDepositRequest(
        @NotBlank @Size(max = 255) String reason,
        @Size(max = 26) String authorisedByUid,
        String idempotencyKey
) {}
