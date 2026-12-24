package com.erp.modules.reporting.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One week of the forward cash forecast (G-60, PG-14).
 *
 * <p>{@code closingBalance = openingBalance + customerReceipts + standingOrderReceipts
 * − supplierPayments − payrollPayments}. Week 1 also carries every item already overdue on the
 * start date, because it is still expected and the earliest it can now move is this week.
 */
public record CashForecastWeekDto(
        int        weekNo,
        LocalDate  fromDate,
        LocalDate  toDate,
        BigDecimal openingBalance,
        BigDecimal customerReceipts,
        BigDecimal standingOrderReceipts,
        BigDecimal supplierPayments,
        BigDecimal payrollPayments,
        BigDecimal netFlow,
        BigDecimal closingBalance
) {}
