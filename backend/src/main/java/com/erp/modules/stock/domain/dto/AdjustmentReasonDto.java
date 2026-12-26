package com.erp.modules.stock.domain.dto;

/** One adjustment reason the caller may use, and in which direction (ADR-0084 C-1). */
public record AdjustmentReasonDto(String code, boolean allowIncrease, boolean allowDecrease) {
}
