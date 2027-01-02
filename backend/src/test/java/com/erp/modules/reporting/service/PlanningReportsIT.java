package com.erp.modules.reporting.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDraft.LineDraft;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.repository.ChartOfAccountRepository;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.domain.entity.UserBranch;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.iam.repository.UserBranchRepository;
import com.erp.modules.parties.domain.dto.CreateCustomerRequest;
import com.erp.modules.parties.domain.dto.CreateSupplierRequest;
import com.erp.modules.parties.domain.dto.CustomerDto;
import com.erp.modules.parties.domain.dto.SupplierDto;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.domain.enums.SupplierKind;
import com.erp.modules.parties.service.CustomerService;
import com.erp.modules.parties.service.SupplierService;
import com.erp.modules.reporting.domain.dto.BranchComparisonDto;
import com.erp.modules.reporting.domain.dto.BranchPnlColumnDto;
import com.erp.modules.reporting.domain.dto.CashForecastDto;
import com.erp.modules.reporting.domain.dto.CashForecastInputDto;
import com.erp.modules.reporting.domain.dto.IncomeStatementDto;
import com.erp.modules.reporting.domain.dto.ManagementPackDto;
import com.erp.modules.reporting.domain.dto.PackPnlLineDto;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.PlanningReportFlattener;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.domain.Ulid;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * G-60 owner planning reports on real Postgres: branch P&amp;L comparison, forward cash forecast
 * and the management-accounts pack.
 *
 * <p>Bars:
 * <ol>
 *   <li>Branch columns + the company-level column == the company Income Statement; each branch
 *       column == that branch's own Income Statement.
 *   <li>A branch-limited caller sees only their branches, never the company-level column, and is
 *       refused another branch's forecast.
 *   <li>The forecast opens on the ledger's cash, puts overdue items in week 1, leaves disputed
 *       invoices and held bills out (listed), and rolls forward week by week.
 *   <li>The pack assembles from the same statements and exports to one workbook.
 * </ol>
 */
class PlanningReportsIT extends PostgresIntegrationTest {

    private static final String TZS = "TZS";
    private static final LocalDate MARCH_START = LocalDate.of(2026, 3, 1);
    private static final LocalDate MARCH_END   = LocalDate.of(2026, 3, 31);

    @Autowired private PlanningReportService    planning;
    @Autowired private ReportingService         reporting;
    @Autowired private PlanningReportFlattener  flattener;
    @Autowired private TabularExporter          exporter;
    @Autowired private GLPostingService         glPosting;
    @Autowired private ChartOfAccountService    chartOfAccountService;
    @Autowired private FiscalCalendarService    fiscalCalendarService;
    @Autowired private GlConfigService          glConfigService;
    @Autowired private ChartOfAccountRepository accountRepo;
    @Autowired private OrganisationRepository   organisations;
    @Autowired private CompanyRepository        companies;
    @Autowired private BranchRepository         branches;
    @Autowired private AppUserRepository        users;
    @Autowired private UserBranchRepository     userBranches;
    @Autowired private PasswordEncoder          passwordEncoder;
    @Autowired private IamTestData              testData;
    @Autowired private CustomerService          customerService;
    @Autowired private SupplierService          supplierService;
    @Autowired private CompanyCalendar          calendar;
    @Autowired private JdbcTemplate             jdbc;

    private Organisation org;
    private Company company;
    private Branch  branchA;
    private Branch  branchB;
    private Branch  branchC;
    private Long    rootId;
    private LocalDate today;
    private final Map<String, Long> acct = new HashMap<>();

    @BeforeEach
    void setUp() {
        testData.clearAll();

        org     = organisations.save(new Organisation("PLAN IT Org"));
        company = companies.save(new Company(org, "PLAN", "Planning IT Co"));
        branchA = branches.save(new Branch(company, "PLANA", "Arusha"));
        branchB = branches.save(new Branch(company, "PLANB", "Dodoma"));
        branchC = branches.save(new Branch(company, "PLANC", "Mwanza"));
        jdbc.update("DELETE FROM payroll_runs WHERE company_id = ?", company.getId());

        AppUser root = new AppUser("plan_root", passwordEncoder.encode("PlanRoot1!x"), "PLAN Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        rootId = users.save(root).getId();
        asRoot();
        today = calendar.today(company.getId());

        chartOfAccountService.seedDefaults(company.getId());
        // The fixed dates in this test are in 2026.
        fiscalCalendarService.ensureCurrentAndNextYear(company.getId(), LocalDate.of(2026, 1, 1));
        glConfigService.seedDefaults(company.getId());
        for (String code : List.of("1000", "1100", "1200", "1300", "2100", "3000", "4100", "5100", "5200")) {
            acct.put(code, accountRepo.findByCompanyIdAndAccountCode(company.getId(), code)
                    .orElseThrow(() -> new AssertionError("Account " + code + " not seeded")).getId());
        }
        // 1000 is the till cash account — the forecast's opening balance reads it.
        jdbc.update("INSERT INTO cash_bank_accounts (uid, company_id, code, name, account_type, "
                + "currency, gl_account_id) VALUES (?, ?, 'CASH', 'Cash', 'CASH', 'TZS', ?)",
                Ulid.next(), company.getId(), acct.get("1000"));

        // March: Branch A sells 1000 cash at cost 400; Branch B sells 600 on credit;
        // the company pays rent of 150 with no branch.
        post(branchA.getId(), JournalSourceType.SALES, LocalDate.of(2026, 3, 10), "1000", "4100", "1000");
        post(branchA.getId(), JournalSourceType.COGS,  LocalDate.of(2026, 3, 10), "5100", "1300", "400");
        post(branchB.getId(), JournalSourceType.SALES, LocalDate.of(2026, 3, 12), "1200", "4100", "600");
        post(null, JournalSourceType.OPENING_BALANCE,  LocalDate.of(2026, 1, 5),  "1100", "3000", "2000");
        post(null, JournalSourceType.MANUAL,           LocalDate.of(2026, 3, 20), "5200", "1100", "150");
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    // =========================================================================
    // Branch comparison
    // =========================================================================

    @Test
    void branchComparison_columnsPlusCompanyLevel_equalCompanyIncomeStatement() {
        BranchComparisonDto dto = planning.branchComparison(company.getId(), MARCH_START, MARCH_END);

        assertThat(dto.columns()).extracting(BranchPnlColumnDto::branchName)
                .containsExactly("Arusha", "Dodoma", "Mwanza", "Company-level (no branch)");
        BranchPnlColumnDto a = dto.columns().get(0);
        assertThat(a.revenue()).isEqualByComparingTo("1000");
        assertThat(a.costOfSales()).isEqualByComparingTo("400");
        assertThat(a.grossMarginPct()).isEqualByComparingTo("60.00");
        assertThat(a.netProfit()).isEqualByComparingTo("600");
        assertThat(a.revenueSharePct()).isEqualByComparingTo("62.50");
        BranchPnlColumnDto c = dto.columns().get(2);
        assertThat(c.revenue()).isEqualByComparingTo("0");
        assertThat(c.grossMarginPct()).isNull();
        BranchPnlColumnDto companyLevel = dto.columns().get(3);
        assertThat(companyLevel.unallocated()).isTrue();
        assertThat(companyLevel.operatingExpenses()).isEqualByComparingTo("150");

        IncomeStatementDto whole = reporting.incomeStatement(company.getId(), MARCH_START, MARCH_END, null, null);
        assertThat(dto.total().netProfit()).isEqualByComparingTo(whole.netProfit().current());
        assertThat(dto.total().grossProfit()).isEqualByComparingTo(whole.grossProfit().current());
        IncomeStatementDto aOnly = reporting.incomeStatement(company.getId(), MARCH_START, MARCH_END,
                null, null, branchA.getUid(), false);
        assertThat(a.netProfit()).isEqualByComparingTo(aOnly.netProfit().current());
    }

    @Test
    void branchLimitedCaller_seesOnlyOwnBranch_noCompanyLevel_andIsRefusedAnotherForecast() {
        asClerkOf(branchA);

        BranchComparisonDto dto = planning.branchComparison(company.getId(), MARCH_START, MARCH_END);
        assertThat(dto.columns()).extracting(BranchPnlColumnDto::branchName).containsExactly("Arusha");
        assertThat(dto.total().netProfit()).isEqualByComparingTo("600");

        assertThat(planning.cashForecast(company.getId(), 4, null).header().branchLabel())
                .contains("Arusha");
        assertThatThrownBy(() -> planning.cashForecast(company.getId(), 4, branchB.getUid()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void comparison_rejectsBackwardsDates() {
        assertThatThrownBy(() -> planning.branchComparison(company.getId(), MARCH_END, MARCH_START))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("start date");
    }

    // =========================================================================
    // Cash forecast
    // =========================================================================

    @Test
    void cashForecast_opensOnLedgerCash_overdueInWeekOne_disputedAndHeldListedNotCounted() {
        CustomerDto customer = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.BUSINESS, "Duka la Mama", null, "111-222-333", null, null,
                null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT, null, null, null));
        SupplierDto supplier = supplierService.create(new CreateSupplierRequest(
                company.getId(), PartyType.INDIVIDUAL, "Mbasha", null, null, null, null, null, null,
                null, null, null, null, null, null, SupplierKind.GOODS, null, null));

        invoice(customer.id(), branchA.getId(), "500", today.plusDays(3), false);
        invoice(customer.id(), branchB.getId(), "200", today.minusDays(10), false);  // overdue
        invoice(customer.id(), branchA.getId(), "999", today.plusDays(2), true);     // disputed
        invoice(customer.id(), branchA.getId(), "300", today.plusDays(200), false);  // after horizon
        bill(supplier.id(), branchA.getId(), "400", today.plusDays(10), "APPROVED");
        bill(supplier.id(), branchA.getId(), "777", today.plusDays(5), "HELD");

        CashForecastDto f = planning.cashForecast(company.getId(), null, null);

        assertThat(f.estimate()).isTrue();
        assertThat(f.weeks()).isEqualTo(8);
        assertThat(f.weekRows()).hasSize(8);
        assertThat(f.startDate()).isEqualTo(today);
        assertThat(f.openingCash()).isEqualByComparingTo("1000");     // Branch A's cash sale
        assertThat(f.weekRows().get(0).customerReceipts()).isEqualByComparingTo("700");
        assertThat(f.weekRows().get(1).supplierPayments()).isEqualByComparingTo("400");
        assertThat(f.closingCash()).isEqualByComparingTo(
                f.openingCash().add(f.totalReceipts()).subtract(f.totalPayments()));
        assertThat(input(f, "AR_OVERDUE").amount()).isEqualByComparingTo("200");
        assertThat(input(f, "AR_DISPUTED").amount()).isEqualByComparingTo("999");
        assertThat(input(f, "AR_DISPUTED").included()).isFalse();
        assertThat(input(f, "AR_LATER").amount()).isEqualByComparingTo("300");
        assertThat(input(f, "AP_HELD").amount()).isEqualByComparingTo("777");
        assertThat(f.notIncluded()).anyMatch(s -> s.contains("VAT"));

        // Branch B only: its overdue invoice, none of Branch A's documents or cash.
        CashForecastDto b = planning.cashForecast(company.getId(), 4, branchB.getUid());
        assertThat(b.openingCash()).isEqualByComparingTo("0");
        assertThat(b.weekRows().get(0).customerReceipts()).isEqualByComparingTo("200");
        assertThat(b.totalPayments()).isEqualByComparingTo("0");
    }

    @Test
    void cashForecast_projectsTheLastPaidPayroll() {
        YearMonth last = YearMonth.from(today).minusMonths(1);
        jdbc.update("INSERT INTO payroll_runs (uid, company_id, run_number, period_year, period_month, "
                + "pay_date, status, net_total) VALUES (?, ?, 'PR-1', ?, ?, ?, 'PAID', 1000)",
                Ulid.next(), company.getId(), last.getYear(), last.getMonthValue(), last.atDay(25));

        CashForecastDto f = planning.cashForecast(company.getId(), 8, null);

        CashForecastInputDto projected = input(f, "PAYROLL_PROJECTED");
        // This month and at least the next fall inside eight weeks.
        assertThat(projected.itemCount()).isGreaterThanOrEqualTo(2);
        assertThat(projected.amount()).isEqualByComparingTo(
                new BigDecimal("1000").multiply(BigDecimal.valueOf(projected.itemCount())));
        assertThat(f.weekRows().stream().map(w -> w.payrollPayments())
                .reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo(projected.amount());
    }

    @Test
    void cashForecast_rejectsAnOutOfRangeHorizon() {
        assertThatThrownBy(() -> planning.cashForecast(company.getId(), 27, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("26 weeks");
    }

    // =========================================================================
    // Management pack
    // =========================================================================

    @Test
    void managementPack_assemblesFromTheStatements_andExportsOneWorkbook() {
        ManagementPackDto pack = planning.managementPack(company.getId(), 2026, 3, null);

        assertThat(pack.monthLabel()).isEqualTo("March 2026");
        assertThat(pack.pnlTies()).isTrue();
        PackPnlLineDto net = pack.pnl().get(pack.pnl().size() - 1);
        assertThat(net.label()).isEqualTo("Net profit");
        assertThat(net.month()).isEqualByComparingTo("1050");      // 600 + 600 − 150
        assertThat(net.priorMonth()).isEqualByComparingTo("0");
        assertThat(net.yearToDate()).isEqualByComparingTo("1050");
        assertThat(pack.balanceSheet().reconciliation().ties()).isTrue();
        assertThat(pack.branches().columns()).isNotEmpty();
        // Root holds every permission, so nothing is left out.
        assertThat(pack.cashForecast()).isNotNull();
        assertThat(pack.ageing()).hasSize(5);
        assertThat(pack.topProducts()).isNotNull();
        assertThat(pack.omitted()).isEmpty();

        var xlsx = exporter.exportAll("Management accounts " + pack.monthLabel(),
                flattener.flatten(pack), ExportFormat.XLSX);
        assertThat(xlsx.content()).isNotEmpty();
    }

    @Test
    void managementPack_withoutSectionPermissions_leavesThemOutAndSaysSo() {
        asClerkOf(branchA);
        ManagementPackDto pack = planning.managementPack(company.getId(), 2026, 3, null);
        assertThat(pack.cashForecast()).isNull();
        assertThat(pack.ageing()).isNull();
        assertThat(pack.topProducts()).isNull();
        assertThat(pack.omitted()).hasSize(3);
        assertThat(pack.scopeLabel()).contains("Arusha");
        assertThat(pack.pnl().get(pack.pnl().size() - 1).month()).isEqualByComparingTo("600");
    }

    @Test
    void managementPack_refusesAFutureMonth() {
        YearMonth next = YearMonth.from(today).plusMonths(1);
        assertThatThrownBy(() -> planning.managementPack(company.getId(), next.getYear(),
                next.getMonthValue(), null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // -------------------------------------------------------------------------

    private void asRoot() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "plan_root", true, company.getId(), branchA.getId(), null));
    }

    private void asClerkOf(Branch branch) {
        AppUser u = new AppUser("plan_clerk", passwordEncoder.encode("PlanClerk1!x"), "PLAN Clerk");
        u.setOrganisationId(org.getId());
        AppUser clerk = users.save(u);
        testData.seedMembership(clerk.getUid(), company.getUid());
        userBranches.save(new UserBranch(clerk.getId(), branch, clerk.getId()));
        RequestContext.set(new RequestContext.Principal(
                clerk.getId(), "plan_clerk", false, company.getId(), branch.getId(), null, org.getId()));
    }

    private void post(Long branchId, JournalSourceType source, LocalDate date,
                      String debitCode, String creditCode, String amount) {
        BigDecimal amt = new BigDecimal(amount);
        glPosting.post(new JournalEntryDraft(company.getId(), branchId, date,
                "PLAN IT " + source, source, null, null, rootId,
                List.of(new LineDraft(acct.get(debitCode), amt, null, TZS, null),
                        new LineDraft(acct.get(creditCode), null, amt, TZS, null))));
    }

    private void invoice(Long customerId, Long branchId, String amount, LocalDate due, boolean disputed) {
        jdbc.update("""
                INSERT INTO ar_invoices (uid, company_id, branch_id, customer_id, source, original_amount,
                    outstanding_amount, currency, invoice_date, due_date, status, disputed)
                VALUES (?, ?, ?, ?, 'OPENING_BALANCE', ?, ?, 'TZS', ?, ?, 'OPEN', ?)
                """, Ulid.next(), company.getId(), branchId, customerId, new BigDecimal(amount),
                new BigDecimal(amount), due.minusDays(30), due, disputed);
    }

    private void bill(Long supplierId, Long branchId, String amount, LocalDate due, String status) {
        jdbc.update("""
                INSERT INTO supplier_bills (uid, company_id, branch_id, supplier_id, bill_number,
                    supplier_invoice_no, source, bill_date, due_date, net_amount, gross_amount,
                    outstanding_amount, currency, status)
                VALUES (?, ?, ?, ?, ?, ?, 'BILL', ?, ?, ?, ?, ?, 'TZS', ?)
                """, Ulid.next(), company.getId(), branchId, supplierId, "B-" + amount, "SI-" + amount,
                due.minusDays(30), due, new BigDecimal(amount), new BigDecimal(amount),
                new BigDecimal(amount), status);
    }

    private static CashForecastInputDto input(CashForecastDto f, String key) {
        return f.inputs().stream().filter(i -> i.key().equals(key)).findFirst()
                .orElseThrow(() -> new AssertionError("no input " + key));
    }
}
