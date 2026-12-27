package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** A voucher as the office lists it; {@code cashRefundAmount} only in the answer to a cancel. */
public record VoucherRowDto(
        String uid,
        String last4,
        String kind,
        String customerName,
        BigDecimal initialAmount,
        BigDecimal balance,
        String currency,
        LocalDate expiresOn,
        String status,
        Instant createdAt,
        BigDecimal cashRefundAmount) {}
