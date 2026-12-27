package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A batch sold on a line, in base units (ADR-0083). {@code expired}: it had expired when sold. */
public record SaleLineBatchDto(String lotNumber, LocalDate expiryDate, BigDecimal quantity,
                               boolean expired) {
}
