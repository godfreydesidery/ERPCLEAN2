package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/** What a rider still has to hand in (ADR-0085 C-4): unpaid orders sent out with them. */
public record RiderOwingDto(String riderUid, String riderName, long orders, BigDecimal amount) {}
