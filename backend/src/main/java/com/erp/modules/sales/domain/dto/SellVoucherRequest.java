package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.TenderType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** Selling a gift voucher at the till: not a sale, money the shop then owes. */
public record SellVoucherRequest(
        @NotBlank String sessionUid,
        @NotNull @Positive BigDecimal amount,
        @NotNull TenderType tenderType,
        @Size(max = 80) String reference,
        Long customerId) {}
