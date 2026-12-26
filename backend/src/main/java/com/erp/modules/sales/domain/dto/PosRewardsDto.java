package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/** What the till may offer, with one customer's points (ADR-0086). */
public record PosRewardsDto(
        boolean pointsEnabled,
        boolean vouchersEnabled,
        boolean refundToVoucher,
        BigDecimal spendPerPoint,
        BigDecimal pointValue,
        int minPointsToUse,
        int points,
        BigDecimal pointsValue) {}
