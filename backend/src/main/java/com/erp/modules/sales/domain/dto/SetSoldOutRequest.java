package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

/**
 * Marks an item for the rest of today (ADR-0085 A-1): 0 = sold out, N = only N left counted from now.
 * {@code branchUid} null = the caller's branch.
 */
public record SetSoldOutRequest(
        String branchUid,
        @NotBlank String productUid,
        @NotNull @PositiveOrZero @Digits(integer = 13, fraction = 6) BigDecimal limitQty
) {}
