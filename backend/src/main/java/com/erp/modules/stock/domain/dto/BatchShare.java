package com.erp.modules.stock.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Part of a quantity and the batch it comes from (ADR-0083); a null {@code lotNumber} is stock with
 * no batch.
 */
public record BatchShare(String lotNumber, LocalDate expiryDate, BigDecimal qty, boolean expired) {
}
