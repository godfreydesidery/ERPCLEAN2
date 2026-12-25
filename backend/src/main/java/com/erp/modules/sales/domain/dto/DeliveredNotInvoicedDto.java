package com.erp.modules.sales.domain.dto;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import java.util.List;

/**
 * Delivered but not invoiced (S-02): confirmed deliveries whose goods have left but have not all
 * been billed, as things stand now.
 *
 * @param fromDate   optional delivery-date filter start (ISO); null = from the beginning
 * @param toDate     optional delivery-date filter end (ISO); null = up to today
 * @param deliveries distinct deliveries listed
 */
public record DeliveredNotInvoicedDto(
        ReportCompanyHeaderDto           company,
        String                           fromDate,
        String                           toDate,
        String                           branchName,
        String                           customerName,
        List<DeliveredNotInvoicedRowDto> rows,
        int                              deliveries,
        String                           generatedAt
) {}
