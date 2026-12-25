package com.erp.modules.sales.domain.dto;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import java.util.List;

/**
 * Backorders (PSL-09): lines of CONFIRMED / PARTIALLY_FULFILLED sales orders with quantity still to
 * deliver, as things stand now.
 *
 * @param orders distinct orders listed
 */
public record BackorderReportDto(
        ReportCompanyHeaderDto company,
        String                 branchName,
        String                 customerName,
        List<BackorderRowDto>  rows,
        int                    orders,
        String                 generatedAt
) {}
