package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.TenderType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** A tip given apart from the payment, taken by the open shift {@code sessionUid} (ADR-0085 A-5). */
public record AddRestaurantTipRequest(
        @NotBlank String sessionUid,
        @NotNull TenderType tenderType,
        @NotNull @DecimalMin("0.01") @Digits(integer = 15, fraction = 2) BigDecimal amount,
        Long cashBankAccountId,
        @Size(max = 80) String reference
) {
    public RestaurantTipRequest tip() {
        return new RestaurantTipRequest(tenderType, amount, cashBankAccountId, reference);
    }
}
