package com.erp.modules.reporting.service;

import com.erp.modules.reporting.domain.dto.BranchComparisonDto;
import com.erp.modules.reporting.domain.dto.CashForecastDto;
import com.erp.modules.reporting.domain.dto.ManagementPackDto;
import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates the owner planning reports (G-60). Holds no SQL of its own beyond the company's
 * base currency; the builders do the reading.
 */
@Service
@Transactional(readOnly = true)
public class PlanningReportServiceImpl implements PlanningReportService {

    /** The longest period the branch comparison reads in one go (a little over two years). */
    static final int MAX_COMPARISON_DAYS = 800;

    private final ScopeGuard               scopeGuard;
    private final StatementScopeResolver   scopeResolver;
    private final ReportCompanyHeaderQuery companyHeaderQuery;
    private final BranchComparisonBuilder  branchBuilder;
    private final CashForecastBuilder      forecastBuilder;
    private final ManagementPackBuilder    packBuilder;
    private final CompanyCalendar          calendar;
    private final JdbcTemplate             jdbc;

    public PlanningReportServiceImpl(ScopeGuard scopeGuard,
                                     StatementScopeResolver scopeResolver,
                                     ReportCompanyHeaderQuery companyHeaderQuery,
                                     BranchComparisonBuilder branchBuilder,
                                     CashForecastBuilder forecastBuilder,
                                     ManagementPackBuilder packBuilder,
                                     CompanyCalendar calendar,
                                     JdbcTemplate jdbc) {
        this.scopeGuard         = scopeGuard;
        this.scopeResolver      = scopeResolver;
        this.companyHeaderQuery = companyHeaderQuery;
        this.branchBuilder      = branchBuilder;
        this.forecastBuilder    = forecastBuilder;
        this.packBuilder        = packBuilder;
        this.calendar           = calendar;
        this.jdbc               = jdbc;
    }

    @Override
    public BranchComparisonDto branchComparison(Long companyId, LocalDate fromDate, LocalDate toDate) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        if (fromDate == null || toDate == null) {
            throw new IllegalArgumentException("Choose the dates the comparison should cover.");
        }
        if (fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("The start date cannot be after the end date.");
        }
        if (fromDate.plusDays(MAX_COMPARISON_DAYS).isBefore(toDate)) {
            throw new IllegalArgumentException(
                    "Choose a period of two years or less for the branch comparison.");
        }
        ReportCompanyHeaderDto company = companyHeaderQuery.forCompany(companyId);
        StatementScope scope = scopeResolver.resolve(companyId, null, false);
        return branchBuilder.build(companyId, company.name(), baseCurrency(companyId), scope,
                fromDate, toDate);
    }

    @Override
    public CashForecastDto cashForecast(Long companyId, Integer weeks, String branchUid) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        int w = weeks == null ? CashForecastBuilder.DEFAULT_WEEKS : weeks;
        if (w < 1 || w > CashForecastBuilder.MAX_WEEKS) {
            throw new IllegalArgumentException(
                    "Choose between 1 and " + CashForecastBuilder.MAX_WEEKS + " weeks.");
        }
        ReportCompanyHeaderDto company = companyHeaderQuery.forCompany(companyId);
        StatementScope scope = scopeResolver.resolve(companyId, branchUid, false);
        return forecastBuilder.build(companyId, company.name(), baseCurrency(companyId), scope,
                calendar.today(companyId), w);
    }

    @Override
    public ManagementPackDto managementPack(Long companyId, int year, int month, String branchUid) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        if (month < 1 || month > 12 || year < 2000 || year > 2999) {
            throw new IllegalArgumentException("Choose the month the pack should cover.");
        }
        YearMonth ym = YearMonth.of(year, month);
        LocalDate today = calendar.today(companyId);
        if (ym.atDay(1).isAfter(today)) {
            throw new IllegalArgumentException("Choose a month that has already started.");
        }
        ReportCompanyHeaderDto company = companyHeaderQuery.forCompany(companyId);
        StatementScope scope = scopeResolver.resolve(companyId, branchUid, false);
        return packBuilder.build(companyId, company, baseCurrency(companyId), scope,
                branchUid == null || branchUid.isBlank() ? null : branchUid.trim(), ym, today);
    }

    // -------------------------------------------------------------------------

    private String baseCurrency(Long companyId) {
        List<String> rows = jdbc.query("SELECT base_currency FROM companies WHERE id = ?",
                (rs, n) -> rs.getString(1), companyId);
        String c = rows.isEmpty() ? null : rows.get(0);
        return c == null || c.isBlank() ? "TZS" : c;
    }
}
