package com.erp.modules.reporting.service;

import com.erp.modules.reporting.domain.dto.AmountPairDto;
import com.erp.modules.reporting.domain.dto.BalanceSheetDto;
import com.erp.modules.reporting.domain.dto.BranchComparisonDto;
import com.erp.modules.reporting.domain.dto.CashForecastDto;
import com.erp.modules.reporting.domain.dto.IncomeStatementDto;
import com.erp.modules.reporting.domain.dto.ManagementPackDto;
import com.erp.modules.reporting.domain.dto.PackAgeingRowDto;
import com.erp.modules.reporting.domain.dto.PackPnlLineDto;
import com.erp.modules.reporting.domain.dto.PackTopProductDto;
import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.reporting.domain.dto.StatementLineDto;
import com.erp.modules.reporting.domain.dto.StatementSectionDto;
import com.erp.modules.reporting.domain.enums.StatementSection;
import com.erp.modules.sales.domain.dto.ProfitabilityReportDto;
import com.erp.modules.sales.domain.dto.ProfitabilityRowDto;
import com.erp.modules.sales.service.ProfitabilityReportQuery;
import com.erp.platform.security.PermissionChecks;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Assembles the monthly management-accounts pack (G-60, PF-14) from statements and reports that
 * already exist — the same builders behind the Income Statement, Balance Sheet, the branch
 * comparison, the cash forecast and the Profitability Report — so every page of the pack ties to
 * the screen it came from.
 *
 * <p>The P&amp;L and Balance Sheet are the pack's core and the endpoint's own gate. The other
 * sections each keep their own screen's gate: a caller without it gets the pack without that
 * section and a line saying so, never a section they could not open on screen.
 */
@Component
@Transactional(readOnly = true)
public class ManagementPackBuilder {

    static final int TOP_PRODUCTS = 10;

    private final IncomeStatementBuilder    plBuilder;
    private final BalanceSheetBuilder       bsBuilder;
    private final BranchComparisonBuilder   branchBuilder;
    private final CashForecastBuilder       forecastBuilder;
    private final AgeingSummaryQuery        ageingQuery;
    private final FiscalYearStartResolver   fyStartResolver;
    private final ProfitabilityReportQuery  profitability;
    private final PermissionChecks          permChecks;

    public ManagementPackBuilder(IncomeStatementBuilder plBuilder,
                                 BalanceSheetBuilder bsBuilder,
                                 BranchComparisonBuilder branchBuilder,
                                 CashForecastBuilder forecastBuilder,
                                 AgeingSummaryQuery ageingQuery,
                                 FiscalYearStartResolver fyStartResolver,
                                 ProfitabilityReportQuery profitability,
                                 PermissionChecks permChecks) {
        this.plBuilder       = plBuilder;
        this.bsBuilder       = bsBuilder;
        this.branchBuilder   = branchBuilder;
        this.forecastBuilder = forecastBuilder;
        this.ageingQuery     = ageingQuery;
        this.fyStartResolver = fyStartResolver;
        this.profitability   = profitability;
        this.permChecks      = permChecks;
    }

    /**
     * {@code assertCanActIn} and the scope resolution must already have run.
     *
     * @param branchUid the branch filter as the caller gave it (for the Profitability Report, which
     *                  resolves and checks it itself), or null
     * @param today     the company's today — the cash forecast starts and the ageing is measured here
     */
    public ManagementPackDto build(Long companyId, ReportCompanyHeaderDto company, String currency,
                                   StatementScope scope, String branchUid, YearMonth month,
                                   LocalDate today) {
        LocalDate monthStart = month.atDay(1);
        LocalDate monthEnd   = month.atEndOfMonth();
        YearMonth prior      = month.minusMonths(1);
        LocalDate yearStart  = fyStartResolver.fyStart(companyId, monthEnd);
        String    name       = company.name();
        List<String> omitted = new ArrayList<>();

        IncomeStatementDto monthly = plBuilder.build(companyId, name, currency, scope,
                monthStart, monthEnd, prior.atDay(1), prior.atEndOfMonth());
        IncomeStatementDto ytd = plBuilder.build(companyId, name, currency, scope,
                yearStart, monthEnd, yearStart, monthEnd);
        List<PackPnlLineDto> pnl = mergePnl(monthly, ytd);
        boolean pnlTies = monthly.reconciliation().ties() && ytd.reconciliation().ties();

        BalanceSheetDto bs = bsBuilder.build(companyId, name, currency, scope,
                monthEnd, prior.atEndOfMonth());

        BranchComparisonDto branches = branchBuilder.build(companyId, name, currency, scope,
                monthStart, monthEnd);

        CashForecastDto forecast = null;
        if (permChecks.has("REPORT.CASHFLOW.VIEW")) {
            forecast = forecastBuilder.build(companyId, name, currency, scope, today,
                    CashForecastBuilder.DEFAULT_WEEKS);
        } else {
            omitted.add("Cash forecast — needs permission to view the Cash-Flow Statement.");
        }

        List<PackAgeingRowDto> ageing = null;
        if (permChecks.has("AR.VIEW") && permChecks.has("AP.VIEW")) {
            ageing = ageingQuery.summary(companyId, scope, today);
        } else {
            omitted.add("Debtors and creditors ageing — needs permission to view receivables and "
                    + "payables.");
        }

        List<PackTopProductDto> top = null;
        if (permChecks.has("SALES.INVOICE.VIEW") && permChecks.has("INVENTORY.VALUATION.VIEW")) {
            top = topProducts(companyId, monthStart, monthEnd, branchUid);
        } else {
            omitted.add("Top products — needs permission to view sales invoices and stock "
                    + "valuation.");
        }

        return new ManagementPackDto(company, currency, label(month), monthStart, monthEnd,
                prior.atDay(1), yearStart, scope.label(), pnl, pnlTies, bs, forecast, ageing,
                today, branches, top, List.copyOf(omitted), Instant.now());
    }

    // -------------------------------------------------------------------------

    /**
     * The month's best sellers from the Profitability Report. Not wrapped in a catch: that query
     * is transactional, and a failure inside it marks the pack's read-only transaction for
     * rollback anyway — a half-caught failure would surface as a confusing error at the end.
     */
    private List<PackTopProductDto> topProducts(Long companyId, LocalDate from, LocalDate to,
                                                String branchUid) {
        ProfitabilityReportDto report = profitability.report(companyId, from, to, branchUid);
        return report.rows().stream()
                .filter(r -> r.netAmount() != null && r.netAmount().signum() > 0)
                .sorted(Comparator.comparing(ProfitabilityRowDto::netAmount).reversed())
                .limit(TOP_PRODUCTS)
                .map(r -> new PackTopProductDto(r.productCode(), r.productName(),
                        r.netAmount(), r.profit()))
                .toList();
    }

    /**
     * The P&amp;L rows: the month's statement (with the prior month as its comparative) laid
     * beside the year-to-date statement, account by account. An account with nothing in any of the
     * three columns is left out; headings, section totals, gross and net profit always print.
     */
    static List<PackPnlLineDto> mergePnl(IncomeStatementDto monthly, IncomeStatementDto ytd) {
        Map<StatementSection, StatementSectionDto> ytdSections = new HashMap<>();
        for (StatementSectionDto s : ytd.sections()) {
            ytdSections.put(s.sectionKey(), s);
        }
        List<PackPnlLineDto> rows = new ArrayList<>();
        for (StatementSectionDto s : monthly.sections()) {
            StatementSectionDto y = ytdSections.get(s.sectionKey());
            Map<String, BigDecimal> ytdByAccount = new HashMap<>();
            if (y != null) {
                for (StatementLineDto l : y.lines()) {
                    ytdByAccount.put(key(l), l.amounts().current());
                }
            }
            rows.add(new PackPnlLineDto("SECTION", null, s.title(), null, null, null));
            for (StatementLineDto l : s.lines()) {
                BigDecimal yv = ytdByAccount.getOrDefault(key(l), BigDecimal.ZERO);
                AmountPairDto a = l.amounts();
                if (a.current().signum() == 0 && a.comparative().signum() == 0 && yv.signum() == 0) {
                    continue;
                }
                rows.add(new PackPnlLineDto("LINE", l.accountCode(), l.accountName(),
                        a.current(), a.comparative(), yv));
            }
            rows.add(new PackPnlLineDto("SUBTOTAL", null, "Total " + s.title().toLowerCase(Locale.ROOT),
                    s.subtotal().current(), s.subtotal().comparative(),
                    y != null ? y.subtotal().current() : BigDecimal.ZERO));
            if (s.sectionKey() == StatementSection.COST_OF_SALES) {
                rows.add(new PackPnlLineDto("TOTAL", null, "Gross profit",
                        monthly.grossProfit().current(), monthly.grossProfit().comparative(),
                        ytd.grossProfit().current()));
            }
        }
        rows.add(new PackPnlLineDto("TOTAL", null, "Net profit",
                monthly.netProfit().current(), monthly.netProfit().comparative(),
                ytd.netProfit().current()));
        return rows;
    }

    private static String key(StatementLineDto l) {
        return l.accountUid() != null ? l.accountUid() : l.accountName();
    }

    static String label(YearMonth month) {
        return month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + month.getYear();
    }
}
