package com.erp.modules.pharmacy.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** A finalised sale whose stock has not posted yet, so it is not in the rows. */
public record WaitingSaleDto(
        String invoiceUid,
        String invoiceNumber,
        Instant finalisedAt,
        BigDecimal qtyInBase) {
}
