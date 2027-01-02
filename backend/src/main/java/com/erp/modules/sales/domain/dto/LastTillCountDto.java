package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/** The cash last counted on a till and not taken to the bank since (ADR-0092). */
public record LastTillCountDto(
        String sessionNumber,
        String closedAt,
        BigDecimal countedCashAmount
) {}
