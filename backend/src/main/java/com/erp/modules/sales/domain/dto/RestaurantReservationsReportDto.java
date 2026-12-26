package com.erp.modules.sales.domain.dto;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import java.math.BigDecimal;
import java.util.List;

/**
 * Bookings and their deposits by day (ADR-0085 C-5). A booking counts on the day it is for;
 * {@code booked} is all of them, whatever became of them. A deposit counts on the day the money
 * moved; a deposit used on a sale that was voided is not counted as used.
 */
public record RestaurantReservationsReportDto(
        ReportCompanyHeaderDto company,
        String fromDate,
        String toDate,
        String branchName,
        String currency,
        List<Row> rows,
        Row totals,
        String generatedAt
) {
    public record Row(String date, long booked, long seated, long noShow, long cancelled,
                      long guests, BigDecimal depositsTaken, BigDecimal depositsUsed,
                      BigDecimal depositsRefunded, BigDecimal depositsKept) {}
}
