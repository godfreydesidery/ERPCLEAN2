package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/** One offer's line on the offers report (ADR-0086). */
public record OffersReportRowDto(
        Long offerId,
        String offerUid,
        String code,
        String name,
        long timesUsed,
        BigDecimal quantity,
        BigDecimal savingAmount,
        BigDecimal salesAmount,
        BigDecimal costAmount,
        BigDecimal marginAmount) {}
