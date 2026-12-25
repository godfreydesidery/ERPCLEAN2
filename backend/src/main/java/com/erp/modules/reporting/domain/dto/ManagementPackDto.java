package com.erp.modules.reporting.domain.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The monthly management-accounts pack (G-60, PF-14): one document assembled from the statements
 * and reports that already exist. Nothing is stored; every section is read when the pack is made.
 *
 * <p>A section the caller may not see (they lack its own view permission) is null and named in
 * {@code omitted}, so a pack never quietly drops a page.
 *
 * @param pnl            the month, the month before and the year to date
 * @param pnlTies        both P&amp;L self-checks tie to the ledger
 * @param balanceSheet   as at the month end, against the prior month end
 * @param cashForecast   the forward forecast from today; null when omitted
 * @param ageing         open customer invoices and supplier bills by days past due; null when omitted
 * @param ageingAsAt     the date the ageing is measured at (the day the pack is made)
 * @param branches       branch P&amp;L for the month, ranked by revenue
 * @param topProducts    the month's best sellers by net sales; null when omitted
 * @param omitted        sections left out and why, in plain words
 */
public record ManagementPackDto(
        ReportCompanyHeaderDto   company,
        String                   currency,
        String                   monthLabel,
        LocalDate                monthStart,
        LocalDate                monthEnd,
        LocalDate                priorMonthStart,
        LocalDate                yearStart,
        String                   scopeLabel,
        List<PackPnlLineDto>     pnl,
        boolean                  pnlTies,
        BalanceSheetDto          balanceSheet,
        CashForecastDto          cashForecast,
        List<PackAgeingRowDto>   ageing,
        LocalDate                ageingAsAt,
        BranchComparisonDto      branches,
        List<PackTopProductDto>  topProducts,
        List<String>             omitted,
        Instant                  generatedAt
) {}
