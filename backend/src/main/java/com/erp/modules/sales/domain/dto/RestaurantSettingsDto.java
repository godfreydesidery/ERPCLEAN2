package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/** A branch's service charge and delivery fee (ADR-0085 A-2); all off when nothing was saved. */
public record RestaurantSettingsDto(
        BigDecimal serviceChargePercent,
        boolean serviceChargeDineIn,
        boolean serviceChargeTakeaway,
        String serviceChargeProductUid,
        String serviceChargeProductName,
        BigDecimal deliveryFeeAmount,
        String deliveryFeeProductUid,
        String deliveryFeeProductName
) {}
