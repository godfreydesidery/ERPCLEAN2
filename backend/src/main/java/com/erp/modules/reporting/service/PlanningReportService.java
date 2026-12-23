package com.erp.modules.reporting.service;

import com.erp.modules.reporting.domain.dto.BranchComparisonDto;
import com.erp.modules.reporting.domain.dto.CashForecastDto;
import com.erp.modules.reporting.domain.dto.ManagementPackDto;
import java.time.LocalDate;

/**
 * Owner planning reports (G-60): the branch P&amp;L comparison, the forward cash forecast and the
 * monthly management-accounts pack. Read-only, computed on demand, nothing stored.
 *
 * <p>Every method asserts the caller may act in the company FIRST, then resolves the optional
 * branch filter together with the company ({@link StatementScopeResolver}): a branch-limited
 * caller is narrowed to their own branches and refused anyone else's.
 */
public interface PlanningReportService {

    /** Branch P&amp;L side by side for [fromDate, toDate], with the company-level column. */
    BranchComparisonDto branchComparison(Long companyId, LocalDate fromDate, LocalDate toDate);

    /**
     * Forward cash forecast from the company's today.
     *
     * @param weeks     1..26; null means 8
     * @param branchUid optional — that branch's cash, open items, payroll and standing orders only
     */
    CashForecastDto cashForecast(Long companyId, Integer weeks, String branchUid);

    /**
     * The management-accounts pack for one calendar month.
     *
     * @param branchUid optional branch filter for every section
     */
    ManagementPackDto managementPack(Long companyId, int year, int month, String branchUid);
}
