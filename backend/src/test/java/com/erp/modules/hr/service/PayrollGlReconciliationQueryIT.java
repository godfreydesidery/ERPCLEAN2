package com.erp.modules.hr.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.hr.domain.dto.CreateContractRequest;
import com.erp.modules.hr.domain.dto.CreateEmployeeRequest;
import com.erp.modules.hr.domain.dto.CreatePayrollRunRequest;
import com.erp.modules.hr.domain.dto.PayrollGlReconLineDto;
import com.erp.modules.hr.domain.dto.PayrollGlReconRunDto;
import com.erp.modules.hr.domain.dto.PayrollGlReconciliationDto;
import com.erp.modules.hr.domain.dto.PayrollLiabilityRollForwardDto;
import com.erp.modules.hr.domain.dto.PayrollRunDto;
import com.erp.modules.hr.domain.enums.ContractType;
import com.erp.modules.hr.domain.enums.PayrollRunStatus;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventDispatcher;
import com.erp.platform.events.DomainEventRepository;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * G-59: the payroll-to-GL reconciliation against a real database — a posted run ties out account
 * by account to the journal {@code PayrollPostingHandler} wrote, a run whose posting never reached
 * the ledger is flagged, a reversed run nets to nothing, and the liability roll-forward picks up
 * the run's credits.
 */
class PayrollGlReconciliationQueryIT extends PostgresIntegrationTest {

    @Autowired private PayrollGlReconciliationQuery reconQuery;
    @Autowired private PayrollRunService payrollRunService;
    @Autowired private EmployeeService employeeService;
    @Autowired private ContractServiceImpl contractService;
    @Autowired private HrStatutorySeeder statutorySeeder;
    @Autowired private HrGlSeeder hrGlSeeder;
    @Autowired private ChartOfAccountService chartOfAccountService;
    @Autowired private FiscalCalendarService fiscalCalendarService;
    @Autowired private GlConfigService glConfigService;
    @Autowired private DomainEventRepository domainEventRepository;
    @Autowired private DomainEventDispatcher dispatcher;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;

    private Company company;
    private Branch branch;
    private Long rootId;

    private static final LocalDate PAY_DATE = LocalDate.of(2026, 6, 30);
    private static final LocalDate FROM     = LocalDate.of(2026, 6, 1);
    private static final short PERIOD_YEAR  = (short) 2026;
    private static final short PERIOD_MONTH = (short) 6;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        Organisation org = organisations.save(new Organisation("Payroll Recon IT Org"));
        company = companies.save(new Company(org, "PYREC", "Payroll Recon IT Co"));
        branch  = branches.save(new Branch(company, "PYR1", "Payroll Recon IT Branch"));
        AppUser root = new AppUser("pyrec_root", passwordEncoder.encode("RootPass1!"), "Recon Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        rootId = users.save(root).getId();
        setContext();

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        hrGlSeeder.seedDefaults(company.getId());
        statutorySeeder.seedDefaults(company.getId());

        String employeeUid = employeeService.create(new CreateEmployeeRequest(
                "Amina", "Hassan", null, null, null, null,
                LocalDate.of(1990, 5, 15), "F",
                LocalDate.of(2024, 1, 1),
                null, "Accountant", branch.getId(), null,
                null, null, null, null, null, null,
                null, null, null, null, null, null)).uid();
        contractService.createForEmployee(employeeUid, new CreateContractRequest(
                ContractType.PERMANENT, new BigDecimal("800000"),
                LocalDate.of(2024, 1, 1), null, true, true, false, true, true));
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void aPostedRunTiesOutToItsJournal_andTheLiabilitiesRollForward() {
        PayrollRunDto posted = createCalculateApprovePost();
        dispatcher.dispatchOne(event(DomainEventType.PAYROLL_FINALISED, posted.uid()).getId());
        setContext();

        PayrollGlReconciliationDto dto = reconQuery.reconcile(company.getId(), FROM, PAY_DATE);

        assertThat(dto.runs()).hasSize(1);
        assertThat(dto.runsWithDifferences()).isZero();
        PayrollGlReconRunDto run = dto.runs().get(0);
        assertThat(run.reconciled()).isTrue();
        assertThat(run.journalCount()).isEqualTo(1);
        assertThat(run.note()).isNull();
        assertThat(run.grossTotal()).isEqualByComparingTo("800000");
        assertThat(run.lines()).isNotEmpty().allSatisfy(l ->
                assertThat(l.difference()).isEqualByComparingTo("0"));
        PayrollGlReconLineDto net = run.lines().stream()
                .filter(l -> l.components().contains("NET_WAGES")).findFirst().orElseThrow();
        assertThat(net.glAmount()).isEqualByComparingTo(run.netTotal());
        assertThat(net.accountCode()).isNotBlank();

        PayrollLiabilityRollForwardDto paye = dto.liabilities().stream()
                .filter(l -> l.components().contains("PAYE")).findFirst().orElseThrow();
        assertThat(paye.openingBalance()).isEqualByComparingTo("0");
        assertThat(paye.payrollPostings()).isEqualByComparingTo(run.payeTotal());
        assertThat(paye.closingBalance()).isEqualByComparingTo(run.payeTotal());
    }

    @Test
    void aPostedRunWhoseJournalNeverArrivedIsFlagged() {
        createCalculateApprovePost();   // PAYROLL.FINALISED left undispatched

        PayrollGlReconciliationDto dto = reconQuery.reconcile(company.getId(), FROM, PAY_DATE);

        assertThat(dto.runsWithDifferences()).isEqualTo(1);
        PayrollGlReconRunDto run = dto.runs().get(0);
        assertThat(run.reconciled()).isFalse();
        assertThat(run.journalCount()).isZero();
        assertThat(run.note()).contains("No ledger journal");
    }

    @Test
    void aReversedRunNetsToNothing() {
        PayrollRunDto posted = createCalculateApprovePost();
        dispatcher.dispatchOne(event(DomainEventType.PAYROLL_FINALISED, posted.uid()).getId());
        setContext();
        payrollRunService.reverse(posted.uid());
        dispatcher.dispatchOne(event(DomainEventType.PAYROLL_REVERSED, posted.uid()).getId());
        setContext();

        PayrollGlReconciliationDto dto = reconQuery.reconcile(company.getId(), FROM, PAY_DATE);

        PayrollGlReconRunDto run = dto.runs().get(0);
        assertThat(run.status()).isEqualTo(PayrollRunStatus.REVERSED);
        assertThat(run.journalCount()).isEqualTo(2);
        assertThat(run.reconciled()).isTrue();
        assertThat(run.lines()).isEmpty();
    }

    @Test
    void anUnpostedRunIsCountedNotListed() {
        payrollRunService.create(new CreatePayrollRunRequest(
                PERIOD_MONTH, PERIOD_YEAR, PAY_DATE, branch.getId()));

        PayrollGlReconciliationDto dto = reconQuery.reconcile(company.getId(), FROM, PAY_DATE);

        assertThat(dto.runs()).isEmpty();
        assertThat(dto.pendingRunCount()).isEqualTo(1);
    }

    private PayrollRunDto createCalculateApprovePost() {
        PayrollRunDto run = payrollRunService.create(new CreatePayrollRunRequest(
                PERIOD_MONTH, PERIOD_YEAR, PAY_DATE, branch.getId()));
        payrollRunService.calculate(run.uid());
        payrollRunService.approve(run.uid());
        return payrollRunService.post(run.uid());
    }

    private DomainEvent event(String eventType, String aggregateUid) {
        return domainEventRepository.findAll().stream()
                .filter(e -> eventType.equals(e.getEventType())
                        && aggregateUid.equals(e.getAggregateUid()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No " + eventType + " for " + aggregateUid));
    }

    private void setContext() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "pyrec_root", true, company.getId(), branch.getId(), null));
    }
}
