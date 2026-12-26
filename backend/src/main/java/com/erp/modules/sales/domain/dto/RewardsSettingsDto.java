package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/** A company's points and voucher settings (ADR-0086); also the body of the PUT. */
public record RewardsSettingsDto(
        String companyUid,
        Boolean pointsEnabled,
        BigDecimal spendPerPoint,
        BigDecimal pointValue,
        Integer minPointsToUse,
        Integer pointsExpiryMonths,
        Boolean vouchersEnabled,
        Integer voucherExpiryMonths,
        Boolean refundToVoucher) {}
