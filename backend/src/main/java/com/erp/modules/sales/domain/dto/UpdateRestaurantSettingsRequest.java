package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Changes a branch's restaurant settings (ADR-0085 A-2). A field left out keeps its saved value; an
 * empty product uid clears that product, and {@code kitchenPaidClearMinutes} 0 goes back to the usual
 * time.
 */
public record UpdateRestaurantSettingsRequest(
        BigDecimal serviceChargePercent,
        Boolean serviceChargeDineIn,
        Boolean serviceChargeTakeaway,
        @Size(max = 26) String serviceChargeProductUid,
        BigDecimal deliveryFeeAmount,
        @Size(max = 26) String deliveryFeeProductUid,
        Integer kitchenPaidClearMinutes
) {}
