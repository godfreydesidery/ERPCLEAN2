package com.erp.modules.parties.domain.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * A customer's whole credit setting (ADR-0084 C-3): it replaces what is stored, so no amount means
 * no limit. No currency means the one already on the limit, else the company's own.
 */
public record UpdateCustomerCreditRequest(
        @PositiveOrZero @Digits(integer = 15, fraction = 4) BigDecimal creditLimitAmount,
        @Size(max = 3) String creditLimitCurrency,
        @NotNull Boolean onHold,
        @Size(max = 255) String holdReason
) {
}
