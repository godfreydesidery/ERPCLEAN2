package com.erp.modules.sales.domain.dto;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Tips per waiter over some days (ADR-0085 A-5). {@code paidOut} is what left the drawer in those
 * days; {@code unpaid} is what was still owed at the end of the last day, earlier tips included.
 * {@code serviceCharge} is the charge on the bills the waiter served, for information: it is the
 * business's income, not the waiter's.
 */
public record RestaurantTipsReportDto(
        ReportCompanyHeaderDto company,
        String fromDate,
        String toDate,
        String currency,
        List<Row> rows,
        Row totals,
        String generatedAt
) {
    public record Row(
            String waiterUid,
            String waiterName,
            BigDecimal cash,
            BigDecimal mobile,
            BigDecimal card,
            BigDecimal total,
            BigDecimal paidOut,
            BigDecimal unpaid,
            BigDecimal serviceCharge
    ) {}
}
