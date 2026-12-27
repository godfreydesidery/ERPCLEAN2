package com.erp.modules.sales.domain.dto;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import java.math.BigDecimal;
import java.util.List;

/**
 * Deliveries by rider (ADR-0085 C-5): the orders sent out in the period. {@code fees} are the fees
 * of orders that did not come back and were not cancelled; {@code averageMinutes} runs from sent
 * out to delivered, null when none was marked delivered.
 */
public record RestaurantDeliveriesReportDto(
        ReportCompanyHeaderDto company,
        String fromDate,
        String toDate,
        String branchName,
        String currency,
        List<Row> rows,
        Row totals,
        String generatedAt
) {
    public record Row(String riderUid, String riderName, long orders, long delivered,
                      long returned, BigDecimal fees, BigDecimal averageMinutes) {}
}
