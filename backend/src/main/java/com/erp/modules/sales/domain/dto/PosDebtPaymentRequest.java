package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.TenderType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * A customer paying off what they owe, at the till (G-44). Recorded as an ordinary AR receipt,
 * applied to the customer's oldest open invoices first; anything left over stays on account.
 *
 * <p>{@code tenderType} is CASH, MOBILE_MONEY or CARD. {@code reference} is required for mobile
 * money (the transaction code) and optional for card (the approval number), at most 40 characters.
 */
public record PosDebtPaymentRequest(
        @NotBlank @Size(max = 26) String customerUid,
        @NotNull @DecimalMin(value = "0.01") BigDecimal amount,
        @NotNull TenderType tenderType,
        @Size(max = 40) String reference
) {}
