package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** What a voucher still holds. */
public record VoucherCheckDto(
        String last4,
        BigDecimal balance,
        String currency,
        LocalDate expiresOn,
        String status) {}
