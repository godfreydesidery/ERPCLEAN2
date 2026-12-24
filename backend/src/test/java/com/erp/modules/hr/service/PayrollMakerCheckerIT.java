package com.erp.modules.hr.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.hr.domain.dto.CreateContractRequest;
import com.erp.modules.hr.domain.dto.CreateEmployeeRequest;
import com.erp.modules.hr.domain.dto.CreateLoanRequest;
import com.erp.modules.hr.domain.dto.CreatePayrollRunRequest;
import com.erp.modules.hr.domain.dto.EmployeeLoanDto;
import com.erp.modules.hr.domain.dto.PayrollRunDto;
import com.erp.modules.hr.domain.entity.Employee;
import com.erp.modules.hr.domain.enums.ContractType;
import com.erp.modules.hr.domain.enums.LoanStatus;
import com.erp.modules.hr.domain.enums.PayrollRunStatus;
import com.erp.modules.hr.repository.EmployeeRepository;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.platform.common.api.ConflictException;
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
 * G-31 payroll maker-checker, end to end against Postgres, signed in as ordinary (non-root) HR
 * users: the preparer cannot approve, the poster cannot reverse, and a loan cannot be approved by
 * whoever recorded it or by the borrower.
 */
class PayrollMakerCheckerIT extends PostgresIntegrationTest {

    @Autowired private PayrollRunService payrollRunService;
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
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

    private Organisation org;
    private Company company;
    private Branch branch;
    private Long maker;
    private Long checker;
    private Long borrowerUser;
    private String employeeUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        org     = organisations.save(new Organisation("Maker Checker Org"));
        company = companies.save(new Company(org, "MKCHK", "Maker Checker Co"));
        branch  = branches.save(new Branch(company, "MKC1", "Maker Checker Branch"));

        Long rootId = user("mkc_root", true);
        maker        = user("mkc_hr_officer", false);
        checker      = user("mkc_hr_manager", false);
        borrowerUser = user("mkc_borrower", false);

        signIn(rootId, true);
        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        hrGlSeeder.seedDefaults(company.getId());
        statutorySeeder.seedDefaults(company.getId());

        employeeUid = employeeService.create(new CreateEmployeeRequest(
                "Neema", "Kileo", null, null, null, null,
                LocalDate.of(1990, 1, 1), "F", LocalDate.of(2024, 1, 1),
                null, "HR Officer", branch.getId(), null,
                null, null, null, null, null, null,
                null, null, null, null, null, null)).uid();
        contractService.createForEmployee(employeeUid, new CreateContractRequest(
                ContractType.PERMANENT, new BigDecimal("800000"), LocalDate.of(2024, 1, 1), null,
                true, true, false, true, true));
        // the employee is also a system user — the would-be borrower
        Employee emp = employeeRepository.findByUid(employeeUid).orElseThrow();
        emp.setUserId(borrowerUser);
        employeeRepository.save(emp);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void preparerCannotApprove_posterCannotReverse_aSecondHrUserCan() {
        signIn(maker, false);
        PayrollRunDto run = payrollRunService.create(new CreatePayrollRunRequest(
                (short) 6, (short) 2026, LocalDate.of(2026, 6, 30), branch.getId()));
        payrollRunService.calculate(run.uid());

        assertThatThrownBy(() -> payrollRunService.approve(run.uid()))
                .isInstanceOf(ConflictException.class)
                .hasMessageStartingWith("Someone else must approve this run.");
        assertThat(payrollRunService.getByUid(run.uid()).status()).isEqualTo(PayrollRunStatus.CALCULATED);

        signIn(checker, false);
        assertThat(payrollRunService.approve(run.uid()).status()).isEqualTo(PayrollRunStatus.APPROVED);
        assertThat(payrollRunService.post(run.uid()).status()).isEqualTo(PayrollRunStatus.POSTED);

        // the checker posted it, so the checker cannot also reverse it
        assertThatThrownBy(() -> payrollRunService.reverse(run.uid()))
                .isInstanceOf(ConflictException.class)
                .hasMessageStartingWith("Someone else must reverse this run.");

        signIn(maker, false);
        assertThat(payrollRunService.reverse(run.uid()).status()).isEqualTo(PayrollRunStatus.REVERSED);
    }

    @Test
    void recalculatingAfterApproval_needsAFreshApprovalBySomeoneElse() {
        signIn(maker, false);
        PayrollRunDto run = payrollRunService.create(new CreatePayrollRunRequest(
                (short) 7, (short) 2026, LocalDate.of(2026, 7, 31), branch.getId()));
        payrollRunService.calculate(run.uid());
        signIn(checker, false);
        payrollRunService.approve(run.uid());
        payrollRunService.calculate(run.uid()); // the checker re-runs it → now a preparer too

        assertThatThrownBy(() -> payrollRunService.approve(run.uid()))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void loan_cannotBeApprovedByWhoeverRecordedIt_orByTheBorrower() {
        long anyGlId = anyGlAccountId();
        Long employeeId = employeeRepository.findByUid(employeeUid).orElseThrow().getId();

        signIn(maker, false);
        EmployeeLoanDto loan = loanService.create(employeeUid, new CreateLoanRequest(
                employeeId, new BigDecimal("300000"), new BigDecimal("50000"), anyGlId,
                LocalDate.of(2026, 6, 1), "TZS"));
        assertThatThrownBy(() -> loanService.approve(loan.uid()))
                .isInstanceOf(ConflictException.class)
                .hasMessageStartingWith("Someone else must approve this loan.");

        signIn(borrowerUser, false);
        assertThatThrownBy(() -> loanService.approve(loan.uid()))
                .isInstanceOf(ConflictException.class)
                .hasMessage("You cannot approve a loan to yourself. Ask another HR user to approve it.");

        signIn(checker, false);
        assertThat(loanService.approve(loan.uid()).status()).isEqualTo(LoanStatus.ACTIVE);
    }

    private long anyGlAccountId() {
        return jdbc.queryForObject(
                "SELECT id FROM chart_of_accounts WHERE company_id = ? ORDER BY id LIMIT 1",
                Long.class, company.getId());
    }

    private Long user(String username, boolean root) {
        AppUser u = new AppUser(username, passwordEncoder.encode("Passw0rd!Passw0rd"), username);
        u.setRoot(root);
        u.setOrganisationId(org.getId());
        return users.save(u).getId();
    }

    private void signIn(Long userId, boolean root) {
        RequestContext.set(new RequestContext.Principal(userId, "u" + userId, root,
                company.getId(), branch.getId(), null, org.getId()));
    }
}
