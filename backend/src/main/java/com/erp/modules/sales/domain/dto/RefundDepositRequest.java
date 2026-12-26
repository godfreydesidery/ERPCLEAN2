package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Gives a deposit back in cash (ADR-0085 C-2). No {@code amount} means all that is held;
 * {@code authorisedByUid} is the manager who approved at the till.
 */
public record RefundDepositRequest(
        @NotBlank String sessionUid,
        @DecimalMin("0.01") @Digits(integer = 15, fraction = 2) BigDecimal amount,
        @NotBlank @Size(max = 255) String reason,
        @Size(max = 26) String authorisedByUid,
        String idempotencyKey
) {}
