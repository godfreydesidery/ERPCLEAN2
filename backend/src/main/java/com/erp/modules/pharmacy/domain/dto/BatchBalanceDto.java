package com.erp.modules.pharmacy.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** What the register says is in one batch at one location now. */
public record BatchBalanceDto(
        String locationUid,
        String locationName,
        String lotNumber,
        LocalDate expiryDate,
        BigDecimal quantity) {
}
