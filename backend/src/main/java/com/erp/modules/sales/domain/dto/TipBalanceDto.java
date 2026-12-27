package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/** Tips a waiter of the branch has not been given yet (ADR-0085 A-5). */
public record TipBalanceDto(String waiterUid, String waiterName, BigDecimal unpaid) {}
