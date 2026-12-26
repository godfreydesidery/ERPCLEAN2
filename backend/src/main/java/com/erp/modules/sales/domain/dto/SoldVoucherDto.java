package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A voucher just sold. {@code code} is given here only; the server keeps its hash. */
public record SoldVoucherDto(
        String uid,
        String code,
        String last4,
        BigDecimal amount,
        BigDecimal balance,
        String currency,
        LocalDate expiresOn,
        String status) {

    /** The code is as good as cash, so it never reaches a log. */
    @Override
    public String toString() {
        return "SoldVoucherDto[uid=" + uid + ", last4=" + last4 + "]";
    }
}
