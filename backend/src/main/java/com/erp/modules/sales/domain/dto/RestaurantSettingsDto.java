package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/**
 * A branch's service charge and delivery fee (ADR-0085 A-2); all off when nothing was saved.
 *
 * @param kitchenPaidClearMinutes when a paid order leaves the kitchen screen (ADR-0091); null = the
 *                                usual time
 */
public record RestaurantSettingsDto(
        BigDecimal serviceChargePercent,
        boolean serviceChargeDineIn,
        boolean serviceChargeTakeaway,
        String serviceChargeProductUid,
        String serviceChargeProductName,
        BigDecimal deliveryFeeAmount,
        String deliveryFeeProductUid,
        String deliveryFeeProductName,
        Integer kitchenPaidClearMinutes
) {}
