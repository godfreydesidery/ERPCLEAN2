package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.util.List;

/** The orders a rider just settled and their sales, in the order they were asked for. */
public record RiderSettlementDto(
        String riderUid,
        String riderName,
        BigDecimal total,
        String currency,
        List<RestaurantPaymentDto> payments
) {}
