package com.erp.modules.stock.domain.dto;

import java.time.LocalDate;

/**
 * The batch a stock movement must use (ADR-0083). The dates matter only when stock comes in and the
 * batch is new at that location; stock going out needs the number alone.
 */
public record BatchChoice(String lotNumber, LocalDate manufactureDate, LocalDate expiryDate) {

    public static BatchChoice of(String lotNumber) {
        return lotNumber == null || lotNumber.isBlank() ? null
                : new BatchChoice(lotNumber.trim(), null, null);
    }
}
