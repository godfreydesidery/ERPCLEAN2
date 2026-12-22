package com.erp.modules.purchases.domain.dto;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import java.math.BigDecimal;
import java.util.List;

/**
 * Goods Received Not Invoiced (GRNI, B-15 / F-18): receipt lines whose quantity is not yet claimed
 * by a supplier bill, as things stand now.
 *
 * @param fromDate           optional received-from filter (ISO), null = from the beginning
 * @param toDate             optional received-to filter (ISO), null = up to today
 * @param currency           the company's base currency (the total is in it)
 * @param valuesShown        false when the caller may not see stock values: every value is null
 * @param receipts           distinct GRNs listed
 * @param unbilledValue      total unbilled value of the base-currency rows; null when hidden
 * @param otherCurrencyRows  rows in another currency, left out of the total
 */
public record GrniReportDto(
        ReportCompanyHeaderDto company,
        String                 fromDate,
        String                 toDate,
        String                 branchName,
        String                 supplierName,
        String                 currency,
        boolean                valuesShown,
        List<GrniRowDto>       rows,
        int                    receipts,
        BigDecimal             unbilledValue,
        long                   otherCurrencyRows,
        String                 generatedAt
) {}
