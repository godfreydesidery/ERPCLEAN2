package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.util.List;

/** A customer's points and the latest 100 movements (ADR-0086). */
public record CustomerPointsDto(
        String customerUid,
        int points,
        BigDecimal pointsValue,
        List<PointEntryDto> entries) {}
