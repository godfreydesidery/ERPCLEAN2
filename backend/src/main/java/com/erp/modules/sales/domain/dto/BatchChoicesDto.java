package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.ExpiredStockAction;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** The batches of a product a sale can take, in the order they would be used (ADR-0083). */
public record BatchChoicesDto(boolean allowChoice, ExpiredStockAction expiredAction,
                              int nearExpiryDays, List<Choice> batches, BigDecimal unbatchedQty) {

    public record Choice(String uid, String lotNumber, LocalDate expiryDate, BigDecimal qty,
                         boolean expired, boolean nearExpiry) {
    }
}
