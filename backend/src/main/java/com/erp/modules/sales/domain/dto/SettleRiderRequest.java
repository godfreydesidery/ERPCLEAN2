package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.TenderType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * A rider hands in the money of these orders (ADR-0085 C-4): each is paid in full, all or none.
 * {@code customerId} is used for an order that names no customer of its own.
 */
public record SettleRiderRequest(
        @NotBlank String sessionUid,
        @NotEmpty @Size(max = 100) List<@NotBlank String> orderUids,
        @NotNull TenderType tenderType,
        Long cashBankAccountId,
        @Size(max = 80) String reference,
        @NotNull Long customerId,
        @NotBlank @Size(max = 3) String currency,
        Boolean ageVerified,
        @NotBlank @Size(max = 50) String idempotencyKey
) {}
