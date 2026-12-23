package com.erp.modules.reporting.domain.dto;

import java.math.BigDecimal;

/**
 * One ageing bucket of the management pack: what customers owe and what is owed to suppliers,
 * by how long past the due date, in the base currency (G-60).
 *
 * @param bucket "Not yet due", "1–30 days", "31–60 days", "61–90 days" or "Over 90 days"
 */
public record PackAgeingRowDto(
        String     bucket,
        BigDecimal receivables,
        BigDecimal payables
) {}
