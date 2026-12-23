package com.erp.modules.hr.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.hr.domain.dto.ConfirmFinalPayRequest;
import com.erp.modules.hr.domain.dto.ContractDto;
import com.erp.modules.hr.domain.dto.CreateContractRequest;
import com.erp.modules.hr.domain.dto.CreateEmployeeRequest;
import com.erp.modules.hr.domain.dto.CreateLoanRequest;
import com.erp.modules.hr.domain.dto.CreatePayrollRunRequest;
import com.erp.modules.hr.domain.dto.FinalPayDto;
import com.erp.modules.hr.domain.dto.PayrollLineDto;
import com.erp.modules.hr.domain.dto.PayrollRunDto;
import com.erp.modules.hr.domain.dto.TerminateContractRequest;
import com.erp.modules.hr.domain.entity.PayComponent;
import com.erp.modules.hr.domain.entity.PayrollLineItem;
import com.erp.modules.hr.domain.enums.ContractType;
import com.erp.modules.hr.domain.enums.FinalPayKind;
import com.erp.modules.hr.domain.enums.PayComponentBasis;
import com.erp.modules.hr.domain.enums.PayComponentKind;
import com.erp.modules.hr.domain.enums.PayrollLineStatus;
import com.erp.modules.hr.repository.EmployeeRepository;
import com.erp.modules.hr.repository.PayComponentRepository;
import com.erp.modules.hr.repository.PayrollLineItemRepository;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * G-39 joiners and leavers against Postgres: a mid-month joiner and a mid-month leaver are paid by
 * calendar days, the leaver's HR-confirmed final-pay lines and full loan offset land in their last
 * month, and the leaver is not on the next month's payroll.
 */
class PayrollLeaverFinalPayIT extends PostgresIntegrationTest {

    @Autowired private PayrollRunService payrollRunService;
    @Autowired private FinalPayService finalPayService;
    @Autowired private EmployeeLoanService loanService;
    @Autowired private EmployeeService employeeService;
    @Autowired private ContractServiceImpl contractService;
    @Autowired private HrStatutorySeeder statutorySeeder;
    @Autowired private HrGlSeeder hrGlSeeder;
    @Autowired private ChartOfAccountService chartOfAccountService;
    @Autowired private FiscalCalendarService fiscalCalendarService;
    @Autowired private GlConfigService glConfigService;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;
    @Autowired private EmployeeRepository employeeRepository;
    @Autowired private PayComponentRepository payComponentRepository;
    @Autowired private PayrollLineItemRepository lineItemRepository;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

    private Company company;
    private Branch branch;
    private Long rootId;
    private String joinerUid;
    private String leaverUid;
    private String leaverContractUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        Organisation org = organisations.save(new Organisation("Leaver IT Org"));
        company = companies.save(new Company(org, "LVRIT", "Leaver IT Co"));
        branch  = branches.save(new Branch(company, "LVR1", "Leaver IT Branch"));
        AppUser root = new AppUser("lvr_root", passwordEncoder.encode("RootPass1!"), "Leaver Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        rootId = users.save(root).getId();
        RequestContext.set(new RequestContext.Principal(rootId, "lvr_root", true,
                company.getId(), branch.getId(), null, org.getId()));

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        hrGlSeeder.seedDefaults(company.getId());
        statutorySeeder.seedDefaults(company.getId());

        joinerUid = employee("Juma", LocalDate.of(2026, 6, 13));       // 13–30 June = 18 of 30 days
        contract(joinerUid, LocalDate.of(2026, 6, 13));
        leaverUid = employee("Asha", LocalDate.of(2020, 3, 1));        // 6 completed years by June 2026
        leaverContractUid = contract(leaverUid, LocalDate.of(2020, 3, 1)).uid();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void joinerAndLeaver_areProRated_leaverGetsFinalPayAndLoanOffset_andDropsOffNextMonth() {
        long anyGlId = jdbc.queryForObject(
                "SELECT id FROM chart_of_accounts WHERE company_id = ? ORDER BY id LIMIT 1",
                Long.class, company.getId());
        Long leaverId = employeeRepository.findByUid(leaverUid).orElseThrow().getId();
        var loan = loanService.create(leaverUid, new CreateLoanRequest(leaverId, new BigDecimal("2000000"),
                new BigDecimal("100000"), anyGlId, LocalDate.of(2026, 1, 1), "TZS"));
        loanService.approve(loan.uid()); // root: override allowed (and audited)

        // HR records the last working day: 12 June 2026 (12 of 30 days)
        contractService.terminate(leaverContractUid,
                new TerminateContractRequest(LocalDate.of(2026, 6, 12), "Redundancy"));

        FinalPayDto suggested = finalPayService.suggest(leaverUid, false, false, false);
        assertThat(suggested.finalPeriod()).isEqualTo("2026-06");
        assertThat(suggested.completedYears()).isEqualTo(6);
        assertThat(suggested.outstandingLoanTotal()).isEqualByComparingTo("2000000");
        assertThat(suggested.lines()).extracting(l -> l.kind())
                .containsExactly(FinalPayKind.NOTICE_PAY, FinalPayKind.LEAVE_ENCASHMENT, FinalPayKind.SEVERANCE);
        // basic 1,000,000: notice 28 days and severance 7 × 6 = 42 days at 1,000,000 × 12 ÷ 365
        assertThat(suggested.lines().get(0).amount()).isEqualByComparingTo("920548");
        assertThat(suggested.lines().get(2).amount()).isEqualByComparingTo("1380822");

        PayComponent severancePay = payComponentRepository.save(new PayComponent(company.getId(), "SEVER",
                "Severance pay", PayComponentKind.EARNING, PayComponentBasis.FIXED, anyGlId, false, false, rootId));
        FinalPayDto confirmed = finalPayService.confirm(leaverUid, new ConfirmFinalPayRequest(List.of(
                new ConfirmFinalPayRequest.Line(FinalPayKind.SEVERANCE, severancePay.getUid(),
                        new BigDecimal("1380822"))), false, false, false));
        assertThat(confirmed.lines().get(2).confirmedAmount()).isEqualByComparingTo("1380822");
        assertThat(confirmed.lines().get(2).confirmedPayComponent()).isEqualTo("Severance pay");

        // ---- June: both on the payroll, pro-rated
        PayrollRunDto june = payrollRunService.create(new CreatePayrollRunRequest(
                (short) 6, (short) 2026, LocalDate.of(2026, 6, 30), branch.getId()));
        payrollRunService.calculate(june.uid());
        List<PayrollLineDto> juneLines = payrollRunService.listLines(june.uid());
        assertThat(juneLines).hasSize(2);

        PayrollLineDto joinerLine = lineFor(juneLines, "Juma");
        assertThat(joinerLine.grossAmount()).isEqualByComparingTo("600000");
        assertThat(labels(joinerLine)).contains("Pro-rated: 18 of 30 days");

        PayrollLineDto leaverLine = lineFor(juneLines, "Asha");
        // 1,000,000 × 12/30 = 400,000 + severance 1,380,822 (not pro-rated)
        assertThat(leaverLine.grossAmount()).isEqualByComparingTo("1780822");
        assertThat(labels(leaverLine)).contains("Pro-rated: 12 of 30 days", "Severance pay",
                "Loan Repayment: " + loan.loanNumber());
        // the whole 2,000,000 is more than the net pay: all the net goes to the loan, the rest is noted
        assertThat(leaverLine.netAmount()).isEqualByComparingTo("0");
        assertThat(leaverLine.status()).isEqualTo(PayrollLineStatus.OK);
        assertThat(leaverLine.flagReason()).contains("owing after the final pay");

        // ---- July: the leaver is gone, the joiner is paid the full month
        PayrollRunDto july = payrollRunService.create(new CreatePayrollRunRequest(
                (short) 7, (short) 2026, LocalDate.of(2026, 7, 31), branch.getId()));
        payrollRunService.calculate(july.uid());
        List<PayrollLineDto> julyLines = payrollRunService.listLines(july.uid());
        assertThat(julyLines).hasSize(1);
        assertThat(julyLines.get(0).employeeName()).contains("Juma");
        assertThat(julyLines.get(0).grossAmount()).isEqualByComparingTo("1000000");
    }

    private PayrollLineDto lineFor(List<PayrollLineDto> lines, String firstName) {
        return lines.stream().filter(l -> l.employeeName().startsWith(firstName)).findFirst().orElseThrow();
    }

    private List<String> labels(PayrollLineDto line) {
        return lineItemRepository.findByPayrollLineIdOrderByItemKindAscLabelAsc(line.id()).stream()
                .map(PayrollLineItem::getLabel).toList();
    }

    private String employee(String firstName, LocalDate hired) {
        return employeeService.create(new CreateEmployeeRequest(
                firstName, "Test", null, null, null, null,
                LocalDate.of(1990, 1, 1), "F", hired,
                null, "Clerk", branch.getId(), null,
                null, null, null, null, null, null,
                null, null, null, null, null, null)).uid();
    }

    private ContractDto contract(String employeeUid, LocalDate start) {
        return contractService.createForEmployee(employeeUid, new CreateContractRequest(
                ContractType.PERMANENT, new BigDecimal("1000000"), start, null,
                true, true, false, true, true));
    }
}
