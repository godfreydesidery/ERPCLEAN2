package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Gives a waiter their tips from the drawer (ADR-0085 A-5). {@code authorisedByUid} is the manager
 * who approved, as on any till payout; optional.
 */
public record TipPayoutRequest(
        @NotBlank String waiterUid,
        @NotNull @DecimalMin("0.01") @Digits(integer = 15, fraction = 2) BigDecimal amount,
        @Size(max = 26) String authorisedByUid
) {}
