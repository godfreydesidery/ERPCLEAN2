package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.TenderType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * A tip given with a payment (ADR-0085 A-5): cash, mobile money or card. It belongs to the waiter,
 * so it is never part of the bill's payments, its total or its VAT.
 *
 * @param cashBankAccountId the account the money went to, as on a payment; not used for cash
 */
public record RestaurantTipRequest(
        @NotNull TenderType tenderType,
        @NotNull @DecimalMin("0.01") @Digits(integer = 15, fraction = 2) BigDecimal amount,
        Long cashBankAccountId,
        @Size(max = 80) String reference
) {}
