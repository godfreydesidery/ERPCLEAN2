package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Where the money of one till return went (ADR-0086). */
public record ReturnRefundSplitDto(
        BigDecimal cashAmount,
        BigDecimal voucherAmount,
        BigDecimal pointsAmount,
        int pointsTakenBack,
        String voucherCode,
        LocalDate voucherExpiresOn) {

    @Override
    public String toString() {
        return "ReturnRefundSplitDto[cash=" + cashAmount + ", voucher=" + voucherAmount
                + ", points=" + pointsAmount + "]";
    }
}
