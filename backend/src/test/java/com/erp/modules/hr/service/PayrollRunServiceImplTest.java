package com.erp.modules.hr.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.cashbank.service.CashDirectEntryService;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.hr.domain.entity.Employee;
import com.erp.modules.hr.domain.entity.EmployeeLoan;
import com.erp.modules.hr.domain.entity.EmployeeLoanInstallment;
import com.erp.modules.hr.domain.entity.EmployeeRecurringItem;
import com.erp.modules.hr.domain.entity.EmploymentContract;
import com.erp.modules.hr.domain.entity.PayComponent;
import com.erp.modules.hr.domain.entity.PayrollLineItem;
import com.erp.modules.hr.domain.enums.ContractType;
import com.erp.modules.hr.domain.enums.LoanInstallmentStatus;
import com.erp.modules.hr.domain.enums.LoanStatus;
import com.erp.modules.hr.domain.enums.PayComponentBasis;
import com.erp.modules.hr.domain.enums.PayComponentKind;
import org.mockito.ArgumentCaptor;
import com.erp.modules.hr.domain.entity.PayrollLine;
import com.erp.modules.hr.domain.entity.PayrollRun;
import com.erp.modules.hr.domain.enums.PaymentMethod;
import com.erp.platform.common.money.CurrencyCode;
import com.erp.modules.hr.domain.enums.PayrollLineStatus;
import com.erp.modules.hr.domain.enums.PayrollRunStatus;
import com.erp.modules.hr.repository.DepartmentRepository;
import com.erp.modules.hr.repository.EmployeeLoanInstallmentRepository;
import com.erp.modules.hr.repository.EmployeeLoanRepository;
import com.erp.modules.hr.repository.EmployeeRecurringItemRepository;
import com.erp.modules.hr.repository.EmployeeRepository;
import com.erp.modules.hr.repository.EmploymentContractRepository;
import com.erp.modules.hr.repository.LeaveRequestRepository;
import com.erp.modules.hr.repository.PayComponentRepository;
import com.erp.modules.hr.repository.PayrollLineItemRepository;
import com.erp.modules.hr.repository.PayrollLineRepository;
import com.erp.modules.hr.repository.PayrollRunRepository;
import com.erp.modules.hr.repository.PayrollStatutorySnapshotRepository;
import com.erp.modules.hr.repository.PayslipRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Unit tests for PayrollRunServiceImpl — payee snapshot resolution (ADR-0040 D-11)
 * and EFT CSV export formatting.
 */
class PayrollRunServiceImplTest {

    // ---- mocks (only what the constructor needs) ----
    private PayrollRunRepository               runs;
    private PayrollLineRepository              lines;
    private PayrollLineItemRepository          lineItems;
    private PayrollStatutorySnapshotRepository snapshots;
    private PayslipRepository                  payslips;
    private EmployeeRepository                 employees;
    private EmploymentContractRepository       contracts;
    private EmployeeRecurringItemRepository    recurringItems;
    private EmployeeLoanRepository             loans;
    private PayComponentRepository             payComponents;
    private DepartmentRepository               departments;
    private LeaveRequestRepository             leaveRequests;
    private StatutoryCalculator                calculator;
    private HrNumberGenerator                  numberGenerator;
    private OutboxPublisher                    outbox;
    private ScopeGuard                         scopeGuard;
    private AuditService                       audit;
    private CashDirectEntryService             cashDirectEntryService;
    private GLConfigResolver                   glConfigResolver;
    private CompanyRepository                  companies;
    private EmployeeLoanInstallmentRepository  loanInstallments;

    private PayrollRunServiceImpl service;

    @BeforeEach
    void setUp() {
        runs               = mock(PayrollRunRepository.class);
        lines              = mock(PayrollLineRepository.class);
        lineItems          = mock(PayrollLineItemRepository.class);
        snapshots          = mock(PayrollStatutorySnapshotRepository.class);
        payslips           = mock(PayslipRepository.class);
        employees          = mock(EmployeeRepository.class);
        contracts          = mock(EmploymentContractRepository.class);
        recurringItems     = mock(EmployeeRecurringItemRepository.class);
        loans              = mock(EmployeeLoanRepository.class);
        payComponents      = mock(PayComponentRepository.class);
        departments        = mock(DepartmentRepository.class);
        leaveRequests      = mock(LeaveRequestRepository.class);
        calculator         = mock(StatutoryCalculator.class);
        numberGenerator    = mock(HrNumberGenerator.class);
        outbox             = mock(OutboxPublisher.class);
        scopeGuard         = mock(ScopeGuard.class);
        audit              = mock(AuditService.class);
        cashDirectEntryService = mock(CashDirectEntryService.class);
        glConfigResolver   = mock(GLConfigResolver.class);
        companies          = mock(CompanyRepository.class);
        loanInstallments   = mock(EmployeeLoanInstallmentRepository.class);

        service = new PayrollRunServiceImpl(
                runs, lines, lineItems, snapshots, payslips,
                employees, contracts, recurringItems, loans, payComponents,
                departments, leaveRequests, calculator, numberGenerator,
                outbox, scopeGuard, audit, cashDirectEntryService, glConfigResolver, companies,
                loanInstallments, mock(com.erp.modules.iam.service.UserLookupService.class));

        RequestContext.set(new RequestContext.Principal(1L, "test@erp.com", false, 10L, null, null));
    }

    @AfterEach
    void clearContext() {
        RequestContext.clear();
    }

    // =========================================================================
    // snapshotPayee — invoked via calculate(); tested via reflection on private method
    // =========================================================================

    @Nested
    class SnapshotPayeeTests {

        /**
         * BANK_TRANSFER with a valid bank_account_no — snapshot fields populated, line stays OK.
         */
        @Test
        void bankTransfer_withAccount_snapshotsAndLeavesLineOk() throws Exception {
            Employee emp = makeEmployee(PaymentMethod.BANK_TRANSFER,
                    "ACC-001", null, "National Bank", "John Doe Account");
            PayrollLine line = makePayrollLine();

            invokeSnapshotPayee(emp, line);

            assertThat(line.getPayeeMethod()).isEqualTo("BANK_TRANSFER");
            assertThat(line.getPayeeAccountRef()).isEqualTo("ACC-001");
            assertThat(line.getPayeeBankName()).isEqualTo("National Bank");
            assertThat(line.getPayeeAccountName()).isEqualTo("John Doe Account");
            assertThat(line.getStatus()).isEqualTo(PayrollLineStatus.OK);
            assertThat(line.getFlagReason()).isNull();
        }

        /**
         * BANK_TRANSFER with blank bank_account_no — line must be FLAGGED.
         */
        @Test
        void bankTransfer_missingAccount_flagsLine() throws Exception {
            Employee emp = makeEmployee(PaymentMethod.BANK_TRANSFER,
                    "", null, "National Bank", "John Doe Account");
            PayrollLine line = makePayrollLine();

            invokeSnapshotPayee(emp, line);

            assertThat(line.getStatus()).isEqualTo(PayrollLineStatus.FLAGGED);
            assertThat(line.getFlagReason()).contains("bank_account_no is missing");
            // account ref should not be set
            assertThat(line.getPayeeAccountRef()).isNull();
        }

        /**
         * BANK_TRANSFER with null bank_account_no — line must be FLAGGED.
         */
        @Test
        void bankTransfer_nullAccount_flagsLine() throws Exception {
            Employee emp = makeEmployee(PaymentMethod.BANK_TRANSFER,
                    null, null, "Azania Bank", null);
            PayrollLine line = makePayrollLine();

            invokeSnapshotPayee(emp, line);

            assertThat(line.getStatus()).isEqualTo(PayrollLineStatus.FLAGGED);
            assertThat(line.getFlagReason()).contains("BANK_TRANSFER");
        }

        /**
         * MOBILE_MONEY with a valid mobile_money_no — snapshot fields populated, line stays OK.
         */
        @Test
        void mobileMoney_withNumber_snapshotsAndLeavesLineOk() throws Exception {
            Employee emp = makeEmployee(PaymentMethod.MOBILE_MONEY,
                    null, "+255754123456", null, null);
            PayrollLine line = makePayrollLine();

            invokeSnapshotPayee(emp, line);

            assertThat(line.getPayeeMethod()).isEqualTo("MOBILE_MONEY");
            assertThat(line.getPayeeAccountRef()).isEqualTo("+255754123456");
            assertThat(line.getStatus()).isEqualTo(PayrollLineStatus.OK);
        }

        /**
         * MOBILE_MONEY with blank mobile_money_no — line must be FLAGGED.
         */
        @Test
        void mobileMoney_missingNumber_flagsLine() throws Exception {
            Employee emp = makeEmployee(PaymentMethod.MOBILE_MONEY,
                    null, "  ", null, null);
            PayrollLine line = makePayrollLine();

            invokeSnapshotPayee(emp, line);

            assertThat(line.getStatus()).isEqualTo(PayrollLineStatus.FLAGGED);
            assertThat(line.getFlagReason()).contains("mobile_money_no is missing");
        }

        /**
         * CASH — no account ref required; method snapshotted, line stays OK.
         */
        @Test
        void cash_noAccountRequired_lineOk() throws Exception {
            Employee emp = makeEmployee(PaymentMethod.CASH, null, null, null, null);
            PayrollLine line = makePayrollLine();

            invokeSnapshotPayee(emp, line);

            assertThat(line.getPayeeMethod()).isEqualTo("CASH");
            assertThat(line.getPayeeAccountRef()).isNull();
            assertThat(line.getStatus()).isEqualTo(PayrollLineStatus.OK);
        }

        /**
         * CHEQUE — no account ref required; method snapshotted, line stays OK.
         */
        @Test
        void cheque_noAccountRequired_lineOk() throws Exception {
            Employee emp = makeEmployee(PaymentMethod.CHEQUE, null, null, null, null);
            PayrollLine line = makePayrollLine();

            invokeSnapshotPayee(emp, line);

            assertThat(line.getPayeeMethod()).isEqualTo("CHEQUE");
            assertThat(line.getPayeeAccountRef()).isNull();
            assertThat(line.getStatus()).isEqualTo(PayrollLineStatus.OK);
        }

        /**
         * No payment method set — all snapshot fields stay null, line stays OK.
         */
        @Test
        void noPaymentMethod_leavesLineUntouched() throws Exception {
            Employee emp = makeEmployee(null, null, null, null, null);
            PayrollLine line = makePayrollLine();

            invokeSnapshotPayee(emp, line);

            assertThat(line.getPayeeMethod()).isNull();
            assertThat(line.getStatus()).isEqualTo(PayrollLineStatus.OK);
        }
    }

    // =========================================================================
    // exportEftBatch — CSV formatting
    // =========================================================================

    @Nested
    class ExportEftBatchTests {

        @Test
        void exportEftBatch_emptyRun_returnsHeaderOnly() {
            PayrollRun run = makeRun("RUN-UID-001", 10L);
            run.setStatus(PayrollRunStatus.POSTED);
            when(runs.findByUid("RUN-UID-001")).thenReturn(Optional.of(run));
            when(lines.findByPayrollRunIdOrderByEmployeeIdAsc(run.getId())).thenReturn(List.of());

            String csv = service.exportEftBatch("RUN-UID-001");

            assertThat(csv).isEqualTo(
                    "employee_number,employee_name,payee_method,payee_bank_name,"
                  + "payee_account_name,payee_account_ref,net_amount,currency");
        }

        @Test
        void exportEftBatch_singleLine_correctColumns() {
            PayrollRun run = makeRun("RUN-UID-002", 10L);
            run.setStatus(PayrollRunStatus.POSTED);
            when(runs.findByUid("RUN-UID-002")).thenReturn(Optional.of(run));

            PayrollLine line = makePayrollLine();
            setField(line, "employeeNumber", "EMP-000001");
            setField(line, "employeeName", "Alice Smith");
            line.setPayeeMethod("BANK_TRANSFER");
            line.setPayeeBankName("National Bank");
            line.setPayeeAccountName("Alice Smith Account");
            line.setPayeeAccountRef("ACC-9999");
            line.setNetAmount(new BigDecimal("1500000.0000"));
            setField(line, "currency", CurrencyCode.of("TZS"));

            when(lines.findByPayrollRunIdOrderByEmployeeIdAsc(run.getId())).thenReturn(List.of(line));

            String csv = service.exportEftBatch("RUN-UID-002");

            String[] csvLines = csv.split("\n");
            assertThat(csvLines).hasSize(2);
            assertThat(csvLines[0]).startsWith("employee_number,");
            String dataRow = csvLines[1];
            assertThat(dataRow).contains("EMP-000001");
            assertThat(dataRow).contains("Alice Smith");
            assertThat(dataRow).contains("BANK_TRANSFER");
            assertThat(dataRow).contains("National Bank");
            assertThat(dataRow).contains("Alice Smith Account");
            assertThat(dataRow).contains("ACC-9999");
            assertThat(dataRow).contains("1500000.0000");
            assertThat(dataRow).contains("TZS");
        }

        @Test
        void exportEftBatch_nameWithComma_wrapsInQuotes() {
            PayrollRun run = makeRun("RUN-UID-003", 10L);
            run.setStatus(PayrollRunStatus.POSTED);
            when(runs.findByUid("RUN-UID-003")).thenReturn(Optional.of(run));

            PayrollLine line = makePayrollLine();
            setField(line, "employeeNumber", "EMP-000002");
            setField(line, "employeeName", "Smith, Bob");   // comma in name
            line.setPayeeMethod("CASH");
            line.setNetAmount(new BigDecimal("500000.0000"));
            setField(line, "currency", CurrencyCode.of("TZS"));

            when(lines.findByPayrollRunIdOrderByEmployeeIdAsc(run.getId())).thenReturn(List.of(line));

            String csv = service.exportEftBatch("RUN-UID-003");
            String dataRow = csv.split("\n")[1];

            // Name with comma must be quoted
            assertThat(dataRow).contains("\"Smith, Bob\"");
        }

        @Test
        void exportEftBatch_multipleLines_correctRowCount() {
            PayrollRun run = makeRun("RUN-UID-004", 10L);
            run.setStatus(PayrollRunStatus.POSTED);
            when(runs.findByUid("RUN-UID-004")).thenReturn(Optional.of(run));

            PayrollLine l1 = makePayrollLine();
            setField(l1, "employeeNumber", "EMP-000001");
            setField(l1, "employeeName", "Alice");
            l1.setPayeeMethod("BANK_TRANSFER");
            l1.setNetAmount(new BigDecimal("1000000.0000"));
            setField(l1, "currency", CurrencyCode.of("TZS"));

            PayrollLine l2 = makePayrollLine();
            setField(l2, "employeeNumber", "EMP-000002");
            setField(l2, "employeeName", "Bob");
            l2.setPayeeMethod("MOBILE_MONEY");
            l2.setNetAmount(new BigDecimal("800000.0000"));
            setField(l2, "currency", CurrencyCode.of("TZS"));

            when(lines.findByPayrollRunIdOrderByEmployeeIdAsc(run.getId())).thenReturn(List.of(l1, l2));

            String csv = service.exportEftBatch("RUN-UID-004");
            String[] csvLines = csv.split("\n");

            assertThat(csvLines).hasSize(3); // header + 2 data rows
            assertThat(csvLines[1]).contains("EMP-000001");
            assertThat(csvLines[2]).contains("EMP-000002");
        }
    }

    // =========================================================================
    // exportEftBatch — status gate (a bank file is a payment instruction)
    // =========================================================================

    @Nested
    class ExportEftBatchStatusGateTests {

        @ParameterizedTest
        @EnumSource(value = PayrollRunStatus.class, names = {"POSTED", "PAID"})
        void exportEftBatch_postedOrPaid_allowed(PayrollRunStatus status) {
            PayrollRun run = makeRun("RUN-UID-OK", 10L);
            run.setStatus(status);
            when(runs.findByUid("RUN-UID-OK")).thenReturn(Optional.of(run));
            when(lines.findByPayrollRunIdOrderByEmployeeIdAsc(run.getId())).thenReturn(List.of());

            assertThat(service.exportEftBatch("RUN-UID-OK")).startsWith("employee_number,");
        }

        @ParameterizedTest
        @EnumSource(value = PayrollRunStatus.class, names = {"DRAFT", "CALCULATED", "APPROVED"})
        void exportEftBatch_notYetPosted_refusedWithConflict(PayrollRunStatus status) {
            PayrollRun run = makeRun("RUN-UID-EARLY", 10L);
            run.setStatus(status);
            when(runs.findByUid("RUN-UID-EARLY")).thenReturn(Optional.of(run));

            assertThatThrownBy(() -> service.exportEftBatch("RUN-UID-EARLY"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("posted")
                    // friendly: no uid, no enum name, no internal detail
                    .hasMessageNotContaining("RUN-UID-EARLY")
                    .hasMessageNotContaining(status.name());
            verify(lines, never()).findByPayrollRunIdOrderByEmployeeIdAsc(any());
        }

        @Test
        void exportEftBatch_reversed_refusedWithConflict() {
            PayrollRun run = makeRun("RUN-UID-REV", 10L);
            run.setStatus(PayrollRunStatus.REVERSED);
            when(runs.findByUid("RUN-UID-REV")).thenReturn(Optional.of(run));

            assertThatThrownBy(() -> service.exportEftBatch("RUN-UID-REV"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("reversed")
                    .hasMessageNotContaining("RUN-UID-REV");
            verify(lines, never()).findByPayrollRunIdOrderByEmployeeIdAsc(any());
        }

        @Test
        void everyStatusIsEitherAllowedOrRefused_noneSlipsThrough() {
            // Guards against a future status being added and silently allowed.
            for (PayrollRunStatus status : PayrollRunStatus.values()) {
                PayrollRun run = makeRun("RUN-UID-ALL", 10L);
                run.setStatus(status);
                when(runs.findByUid("RUN-UID-ALL")).thenReturn(Optional.of(run));
                boolean allowed = status == PayrollRunStatus.POSTED || status == PayrollRunStatus.PAID;
                if (allowed) {
                    assertThat(service.exportEftBatch("RUN-UID-ALL")).isNotNull();
                } else {
                    assertThatThrownBy(() -> service.exportEftBatch("RUN-UID-ALL"))
                            .as("status %s must be refused", status)
                            .isInstanceOf(ConflictException.class);
                }
            }
        }
    }

    // =========================================================================
    // calculate — PAYE base inputs (G-01), unpaid leave reduces pay (G-02), null-GL deduction (G-13d)
    // =========================================================================

    @Nested
    class CalculateTests {

        private PayrollRun run;
        private Employee emp;
        private EmploymentContract contract;

        @org.junit.jupiter.api.BeforeEach
        void arrange() {
            run = makeRun("RUN-CALC", 10L);
            when(runs.findByUid("RUN-CALC")).thenReturn(Optional.of(run));
            emp = makeEmployee(null, null, null, null, null);
            setField(emp, "id", 5L);
            when(employees.findByCompanyIdAndStatus(any(), any())).thenReturn(List.of(emp));
            contract = new EmploymentContract(10L, 5L, ContractType.PERMANENT,
                    new BigDecimal("1000000"), "TZS", java.time.LocalDate.of(2020, 1, 1), null, 1L);
            when(contracts.findByCompanyIdAndEmployeeIdAndActiveTrue(any(), any()))
                    .thenReturn(Optional.of(contract));
            when(calculator.computeForPeriod(any(), any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(),
                    org.mockito.ArgumentMatchers.anyBoolean()))
                    .thenReturn(new StatutoryCalculator.StatutoryResult(new BigDecimal("1000"),
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                            BigDecimal.ZERO, null, null, null, null, null));
        }

        private void recurring(PayComponent pc, String amount) {
            EmployeeRecurringItem ri = new EmployeeRecurringItem(10L, 5L, 7L, new BigDecimal(amount),
                    java.time.LocalDate.of(2020, 1, 1), null, 1L);
            when(recurringItems.findActiveForEmployee(any(), any(), any())).thenReturn(List.of(ri));
            when(payComponents.findById(7L)).thenReturn(Optional.of(pc));
        }

        private PayrollLine savedLine() {
            ArgumentCaptor<PayrollLine> cap = ArgumentCaptor.forClass(PayrollLine.class);
            verify(lines).save(cap.capture());
            return cap.getValue();
        }

        @Test
        void nonTaxableAllowance_isLeftOutOfTaxablePassedToCalculator() {
            recurring(new PayComponent(10L, "HOUSE", "Housing", PayComponentKind.EARNING,
                    PayComponentBasis.FIXED, 99L, false, false, 1L), "100000");

            service.calculate("RUN-CALC");

            // gross 1.1m, taxable only the 1.0m basic; no unpaid leave
            verify(calculator).computeForPeriod(any(), any(), org.mockito.ArgumentMatchers.eq(new BigDecimal("1100000")),
                    org.mockito.ArgumentMatchers.eq(new BigDecimal("1000000")), any(), any(),
                    org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.eq(true));
        }

        @Test
        void nonMember_isPassedToCalculatorSoNoNssfIsDeducted() {
            contract.setNssfMember(false);
            when(recurringItems.findActiveForEmployee(any(), any(), any())).thenReturn(List.of());

            service.calculate("RUN-CALC");

            verify(calculator).computeForPeriod(any(), any(), any(), any(), any(), any(),
                    org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.eq(false));
        }

        @Test
        void unpaidLeave_reducesGrossPayNetAndTaxable_andShowsOnTheLine() {
            recurring(new PayComponent(10L, "HOUSE", "Housing", PayComponentKind.EARNING,
                    PayComponentBasis.FIXED, 99L, false, false, 1L), "100000");
            // half the fixed 22-day month unpaid
            when(leaveRequests.sumApprovedUnpaidDaysOverlapping(any(), any(), any(), any()))
                    .thenReturn(new BigDecimal("11"));

            service.calculate("RUN-CALC");

            // calculator sees the REDUCED gross (550k) and reduced taxable (500k)
            verify(calculator).computeForPeriod(any(), any(), org.mockito.ArgumentMatchers.eq(new BigDecimal("550000")),
                    org.mockito.ArgumentMatchers.eq(new BigDecimal("500000")), any(), any(),
                    org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.eq(true));
            PayrollLine line = savedLine();
            assertThat(line.getGrossAmount()).isEqualByComparingTo("550000");
            // net = reduced gross − PAYE(1000): pay really goes down (was 1,100,000 − 1,000)
            assertThat(line.getNetAmount()).isEqualByComparingTo("549000");
            ArgumentCaptor<PayrollLineItem> items = ArgumentCaptor.forClass(PayrollLineItem.class);
            verify(lineItems, org.mockito.Mockito.atLeastOnce()).save(items.capture());
            assertThat(items.getAllValues()).anySatisfy(i -> {
                assertThat(i.getLabel()).startsWith("Unpaid leave");
                assertThat(i.getAmount()).isEqualByComparingTo("-550000");
            });
            // run totals follow the line
            assertThat(run.getGrossTotal()).isEqualByComparingTo("550000");
            assertThat(run.getNetTotal()).isEqualByComparingTo("549000");
        }

        @Test
        void unpaidLeave_reducesTheNssfPensionableBaseToo() {
            // owner ruling 2026-12-24: NSSF follows the wages actually earned
            when(recurringItems.findActiveForEmployee(any(), any(), any())).thenReturn(List.of());
            when(leaveRequests.sumApprovedUnpaidDaysOverlapping(any(), any(), any(), any()))
                    .thenReturn(new BigDecimal("11"));

            service.calculate("RUN-CALC");

            // basic 1,000,000, half the 22-day month unpaid → pensionable 500,000
            verify(calculator).computeForPeriod(any(), any(), any(), any(), any(),
                    org.mockito.ArgumentMatchers.eq(new BigDecimal("500000")),
                    org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.eq(true));
        }

        @Test
        void deductionWithoutGlAccount_flagsTheLineNamingIt() {
            recurring(new PayComponent(10L, "SACCO", "Sacco savings", PayComponentKind.DEDUCTION,
                    PayComponentBasis.FIXED, null, false, false, 1L), "20000");

            service.calculate("RUN-CALC");

            PayrollLine line = savedLine();
            assertThat(line.getStatus()).isEqualTo(PayrollLineStatus.FLAGGED);
            assertThat(line.getFlagReason()).contains("Sacco savings").contains("no GL account");
        }
    }

    // =========================================================================
    // post / reverse — pre-flight (G-13a/d), loan repayments (G-03), PAID refusal (G-13c)
    // =========================================================================

    @Nested
    class PostAndReverseTests {

        private PayrollRun run;
        private PayrollLine line;

        @org.junit.jupiter.api.BeforeEach
        void arrange() {
            run = makeRun("RUN-POST", 10L);
            run.setStatus(PayrollRunStatus.APPROVED);
            when(runs.findByUid("RUN-POST")).thenReturn(Optional.of(run));
            line = makePayrollLine();
            setField(line, "id", 55L);
            line.setGrossAmount(new BigDecimal("1000000"));
            line.setNetAmount(new BigDecimal("900000"));
            when(lines.findByPayrollRunIdOrderByEmployeeIdAsc(run.getId())).thenReturn(List.of(line));
            when(payslips.findByPayrollRunIdAndEmployeeId(any(), any())).thenReturn(Optional.empty());
            when(numberGenerator.nextPayslip(any())).thenReturn("PAYSLIP-1");
        }

        private EmployeeLoan loan(String outstanding) {
            EmployeeLoan l = new EmployeeLoan(10L, 2L, "LN-1", new BigDecimal(outstanding),
                    new BigDecimal("30000"), 77L, java.time.LocalDate.of(2024, 1, 1), "TZS", 1L);
            setField(l, "id", 300L);
            l.setStatus(LoanStatus.ACTIVE);
            when(loans.findByCompanyIdAndLoanNumber(10L, "LN-1")).thenReturn(Optional.of(l));
            when(loans.findByCompanyIdAndId(10L, 300L)).thenReturn(Optional.of(l));
            return l;
        }

        private void loanItem(String amount) {
            when(lineItems.findByPayrollLineIdOrderByItemKindAscLabelAsc(55L)).thenReturn(List.of(
                    new PayrollLineItem(55L, 10L, null, "DEDUCTION", "Loan Repayment: LN-1",
                            new BigDecimal(amount), 77L, 1L)));
        }

        @Test
        void post_reducesLoanOutstanding_andWritesInstallment() {
            EmployeeLoan l = loan("100000");
            loanItem("30000");

            service.post("RUN-POST");

            assertThat(l.getOutstandingAmount()).isEqualByComparingTo("70000");
            assertThat(l.getStatus()).isEqualTo(LoanStatus.ACTIVE);
            ArgumentCaptor<EmployeeLoanInstallment> cap = ArgumentCaptor.forClass(EmployeeLoanInstallment.class);
            verify(loanInstallments).save(cap.capture());
            assertThat(cap.getValue().getStatus()).isEqualTo(LoanInstallmentStatus.DEDUCTED);
            assertThat(cap.getValue().getDeductedAmount()).isEqualByComparingTo("30000");
            assertThat(cap.getValue().getDeductedInRunUid()).isEqualTo("RUN-POST");
            assertThat(cap.getValue().getInstallmentNo()).isEqualTo((short) 1);
            assertThat(cap.getValue().getDuePeriod()).isEqualTo("2024-06");
        }

        @Test
        void post_finalInstalment_settlesTheLoan() {
            EmployeeLoan l = loan("20000");
            loanItem("20000");

            service.post("RUN-POST");

            assertThat(l.getOutstandingAmount()).isEqualByComparingTo("0");
            assertThat(l.getStatus()).isEqualTo(LoanStatus.SETTLED);
        }

        @Test
        void post_isIdempotent_neverReducesTwiceForTheSameRun() {
            EmployeeLoan l = loan("100000");
            loanItem("30000");
            EmployeeLoanInstallment already = new EmployeeLoanInstallment(10L, 300L, (short) 1,
                    new BigDecimal("30000"), "2024-06", 1L);
            when(loanInstallments.findByCompanyIdAndDeductedInRunUidAndStatus(
                    10L, "RUN-POST", LoanInstallmentStatus.DEDUCTED)).thenReturn(List.of(already));

            service.post("RUN-POST");

            assertThat(l.getOutstandingAmount()).isEqualByComparingTo("100000");
            verify(loanInstallments, never()).save(any());
        }

        @Test
        void reverse_restoresLoanBalance_andCancelsInstallment() {
            EmployeeLoan l = loan("0");
            l.setStatus(LoanStatus.SETTLED);
            run.setStatus(PayrollRunStatus.POSTED);
            EmployeeLoanInstallment inst = new EmployeeLoanInstallment(10L, 300L, (short) 2,
                    new BigDecimal("30000"), "2024-06", 1L);
            inst.setDeductedAmount(new BigDecimal("20000"));
            inst.setStatus(LoanInstallmentStatus.DEDUCTED);
            when(loanInstallments.findByCompanyIdAndDeductedInRunUidAndStatus(
                    10L, "RUN-POST", LoanInstallmentStatus.DEDUCTED)).thenReturn(List.of(inst));

            service.reverse("RUN-POST");

            assertThat(l.getOutstandingAmount()).isEqualByComparingTo("20000");
            assertThat(l.getStatus()).isEqualTo(LoanStatus.ACTIVE);
            assertThat(inst.getStatus()).isEqualTo(LoanInstallmentStatus.CANCELLED);
            assertThat(run.getStatus()).isEqualTo(PayrollRunStatus.REVERSED);
        }

        @Test
        void reverse_paidRun_isRefusedWithGuidance_andChangesNothing() {
            run.setStatus(PayrollRunStatus.PAID);

            assertThatThrownBy(() -> service.reverse("RUN-POST"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("already been paid")
                    .hasMessageNotContaining("RUN-POST");
            assertThat(run.getStatus()).isEqualTo(PayrollRunStatus.PAID);
            verify(outbox, never()).publish(any(), any(), any(), any(), any(), any(), any());
        }

        @Test
        void post_deductionWithoutGlAccount_isBlockedNamingIt() {
            when(lineItems.findByPayrollLineIdOrderByItemKindAscLabelAsc(55L)).thenReturn(List.of(
                    new PayrollLineItem(55L, 10L, null, "DEDUCTION", "Sacco savings",
                            new BigDecimal("20000"), null, 1L)));

            assertThatThrownBy(() -> service.post("RUN-POST"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("Sacco savings")
                    .hasMessageContaining("no GL account");
            assertThat(run.getStatus()).isEqualTo(PayrollRunStatus.APPROVED);
            verify(outbox, never()).publish(any(), any(), any(), any(), any(), any(), any());
        }

        @Test
        void post_unmappedPostingAccount_isRefusedBeforeTheRunLooksPosted() {
            when(glConfigResolver.resolve(any(), any())).thenThrow(
                    new com.erp.platform.common.api.AccountingSetupException("No account is mapped."));

            assertThatThrownBy(() -> service.post("RUN-POST"))
                    .isInstanceOf(com.erp.platform.common.api.AccountingSetupException.class);
            assertThat(run.getStatus()).isEqualTo(PayrollRunStatus.APPROVED);
            verify(outbox, never()).publish(any(), any(), any(), any(), any(), any(), any());
        }
    }

    // =========================================================================
    // G-39 joiners and leavers — pro-rated by calendar days, leaver's final month, loan offset
    // =========================================================================

    @Nested
    class JoinersLeaversTests {

        private PayrollRun run; // period 2024-06: 30 calendar days

        @org.junit.jupiter.api.BeforeEach
        void arrange() {
            run = makeRun("RUN-JL", 10L);
            when(runs.findByUid("RUN-JL")).thenReturn(Optional.of(run));
            when(calculator.computeForPeriod(any(), any(), any(), any(), any(), any(),
                    org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyBoolean()))
                    .thenReturn(new StatutoryCalculator.StatutoryResult(new BigDecimal("1000"),
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                            BigDecimal.ZERO, null, null, null, null, null));
        }

        private Employee employee(long id, java.time.LocalDate hired) {
            Employee e = new Employee(10L, null, "EMP-" + id, "Asha", "Juma", hired, 1L);
            setField(e, "id", id);
            return e;
        }

        private EmploymentContract contract(long employeeId, java.time.LocalDate start) {
            return new EmploymentContract(10L, employeeId, ContractType.PERMANENT,
                    new BigDecimal("1000000"), "TZS", start, null, 1L);
        }

        private List<PayrollLineItem> savedItems() {
            ArgumentCaptor<PayrollLineItem> cap = ArgumentCaptor.forClass(PayrollLineItem.class);
            verify(lineItems, org.mockito.Mockito.atLeastOnce()).save(cap.capture());
            return cap.getAllValues();
        }

        private PayrollLine savedLine() {
            ArgumentCaptor<PayrollLine> cap = ArgumentCaptor.forClass(PayrollLine.class);
            verify(lines).save(cap.capture());
            return cap.getValue();
        }

        @Test
        void joinerMidMonth_isPaidForCalendarDaysEmployed_andShowsTheProRateLine() {
            Employee joiner = employee(21L, java.time.LocalDate.of(2024, 6, 13)); // 13th..30th = 18 days
            when(employees.findByCompanyIdAndStatus(10L, com.erp.modules.hr.domain.enums.EmploymentStatus.ACTIVE))
                    .thenReturn(List.of(joiner));
            when(contracts.findByCompanyIdAndEmployeeIdAndActiveTrue(10L, 21L))
                    .thenReturn(Optional.of(contract(21L, java.time.LocalDate.of(2024, 6, 13))));

            service.calculate("RUN-JL");

            // gross, taxable, basic and pensionable all follow the 18 of 30 days
            verify(calculator).computeForPeriod(any(), any(),
                    org.mockito.ArgumentMatchers.eq(new BigDecimal("600000")),
                    org.mockito.ArgumentMatchers.eq(new BigDecimal("600000")),
                    org.mockito.ArgumentMatchers.eq(new BigDecimal("600000")),
                    org.mockito.ArgumentMatchers.eq(new BigDecimal("600000")),
                    org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.eq(true));
            assertThat(savedItems()).anySatisfy(i -> {
                assertThat(i.getLabel()).isEqualTo("Pro-rated: 18 of 30 days");
                assertThat(i.getAmount()).isEqualByComparingTo("-400000");
            });
            PayrollLine line = savedLine();
            assertThat(line.getGrossAmount()).isEqualByComparingTo("600000");
            assertThat(line.getNetAmount()).isEqualByComparingTo("599000");
        }

        @Test
        void fullMonthEmployee_hasNoProRateLine() {
            Employee e = employee(23L, java.time.LocalDate.of(2020, 1, 1));
            when(employees.findByCompanyIdAndStatus(10L, com.erp.modules.hr.domain.enums.EmploymentStatus.ACTIVE))
                    .thenReturn(List.of(e));
            when(contracts.findByCompanyIdAndEmployeeIdAndActiveTrue(10L, 23L))
                    .thenReturn(Optional.of(contract(23L, java.time.LocalDate.of(2020, 1, 1))));

            service.calculate("RUN-JL");

            assertThat(savedItems()).noneSatisfy(i -> assertThat(i.getLabel()).startsWith("Pro-rated"));
            assertThat(savedLine().getGrossAmount()).isEqualByComparingTo("1000000");
        }

        @Test
        void joinerAfterTheMonthEnds_isLeftOffThePayroll() {
            Employee future = employee(24L, java.time.LocalDate.of(2024, 7, 5));
            when(employees.findByCompanyIdAndStatus(10L, com.erp.modules.hr.domain.enums.EmploymentStatus.ACTIVE))
                    .thenReturn(List.of(future));
            when(contracts.findByCompanyIdAndEmployeeIdAndActiveTrue(10L, 24L))
                    .thenReturn(Optional.of(contract(24L, java.time.LocalDate.of(2024, 7, 5))));

            service.calculate("RUN-JL");

            verify(lines, never()).save(any());
            assertThat(run.getGrossTotal()).isEqualByComparingTo("0");
        }

        @Test
        void leaverInFinalMonth_isProRated_keepsFinalPayWhole_andLoanIsOffsetUpToNetPay() {
            Employee leaver = employee(22L, java.time.LocalDate.of(2020, 1, 1));
            leaver.setStatus(com.erp.modules.hr.domain.enums.EmploymentStatus.TERMINATED);
            leaver.setTerminationDate(java.time.LocalDate.of(2024, 6, 12)); // 1st..12th = 12 days
            when(employees.findByCompanyIdAndStatusAndTerminationDateGreaterThanEqual(10L,
                    com.erp.modules.hr.domain.enums.EmploymentStatus.TERMINATED, java.time.LocalDate.of(2024, 6, 1)))
                    .thenReturn(List.of(leaver));
            EmploymentContract ended = contract(22L, java.time.LocalDate.of(2020, 1, 1));
            ended.setActive(false);
            when(contracts.findByCompanyIdAndEmployeeId(10L, 22L)).thenReturn(List.of(ended));

            // HR-confirmed severance: a one-off earning, never pro-rated
            EmployeeRecurringItem severance = new EmployeeRecurringItem(10L, 22L, 8L, new BigDecimal("200000"),
                    java.time.LocalDate.of(2024, 6, 1), java.time.LocalDate.of(2024, 7, 31), 4L);
            severance.setNote(FinalPayNotes.noteFor(com.erp.modules.hr.domain.enums.FinalPayKind.SEVERANCE));
            when(recurringItems.findActiveForEmployee(any(), any(), any())).thenReturn(List.of(severance));
            when(payComponents.findById(8L)).thenReturn(Optional.of(new PayComponent(10L, "SEV", "Severance pay",
                    PayComponentKind.EARNING, PayComponentBasis.FIXED, 99L, true, false, 1L)));

            EmployeeLoan loan = new EmployeeLoan(10L, 22L, "LN-9", new BigDecimal("900000"),
                    new BigDecimal("50000"), 77L, java.time.LocalDate.of(2024, 1, 1), "TZS", 1L);
            loan.setStatus(LoanStatus.ACTIVE);
            when(loans.findActiveWithBalance(10L, 22L)).thenReturn(List.of(loan));

            service.calculate("RUN-JL");

            // basic 1,000,000 × 12/30 = 400,000 + severance 200,000 = 600,000 gross
            PayrollLine line = savedLine();
            assertThat(line.getGrossAmount()).isEqualByComparingTo("600000");
            List<PayrollLineItem> items = savedItems();
            assertThat(items).anySatisfy(i -> {
                assertThat(i.getLabel()).isEqualTo("Pro-rated: 12 of 30 days");
                assertThat(i.getAmount()).isEqualByComparingTo("-600000");
            });
            // the whole balance is offset, capped at net pay (600,000 − PAYE 1,000)
            assertThat(items).anySatisfy(i -> {
                assertThat(i.getLabel()).isEqualTo("Loan Repayment: LN-9");
                assertThat(i.getAmount()).isEqualByComparingTo("599000");
            });
            assertThat(line.getLoanDeductionTotal()).isEqualByComparingTo("599000");
            assertThat(line.getNetAmount()).isEqualByComparingTo("0");
            // the remainder is noted, not flagged — the run can still be approved
            assertThat(line.getStatus()).isEqualTo(PayrollLineStatus.OK);
            assertThat(line.getFlagReason()).contains("LN-9").contains("301000 owing");
        }
    }

    // =========================================================================
    // G-31 maker-checker — approve / reverse need a second person; root overrides, audited
    // =========================================================================

    @Nested
    class MakerCheckerTests {

        private PayrollRun run; // created by user 1 (makeRun)

        @org.junit.jupiter.api.BeforeEach
        void arrange() {
            run = makeRun("RUN-MC", 10L);
            run.setStatus(PayrollRunStatus.CALCULATED);
            when(runs.findByUid("RUN-MC")).thenReturn(Optional.of(run));
        }

        private void signIn(long userId, boolean root) {
            RequestContext.set(new RequestContext.Principal(userId, "u" + userId, root, 10L, null, null));
        }

        @Test
        void creatorCannotApprove() {
            signIn(1L, false);
            assertThatThrownBy(() -> service.approve("RUN-MC"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessage("Someone else must approve this run. You prepared it, so a second person"
                            + " has to check it before it is approved.");
            assertThat(run.getStatus()).isEqualTo(PayrollRunStatus.CALCULATED);
        }

        @Test
        void calculatorCannotApprove() {
            run.setUpdatedBy(3L);
            signIn(3L, false);
            assertThatThrownBy(() -> service.approve("RUN-MC")).isInstanceOf(ConflictException.class);
        }

        @Test
        void whoeverConfirmedALeaversFinalPayCannotApprove() {
            PayrollLine line = makePayrollLine(); // employee 2
            when(lines.findByPayrollRunIdOrderByEmployeeIdAsc(999L)).thenReturn(List.of(line));
            EmployeeRecurringItem item = new EmployeeRecurringItem(10L, 2L, 8L, new BigDecimal("100000"),
                    java.time.LocalDate.of(2024, 6, 1), java.time.LocalDate.of(2024, 7, 31), 4L);
            item.setNote(FinalPayNotes.noteFor(com.erp.modules.hr.domain.enums.FinalPayKind.NOTICE_PAY));
            when(recurringItems.findByCompanyIdAndEmployeeId(10L, 2L)).thenReturn(List.of(item));
            signIn(4L, false);

            assertThatThrownBy(() -> service.approve("RUN-MC")).isInstanceOf(ConflictException.class);
        }

        @Test
        void secondPersonApproves() {
            run.setUpdatedBy(1L);
            signIn(2L, false);

            service.approve("RUN-MC");

            assertThat(run.getStatus()).isEqualTo(PayrollRunStatus.APPROVED);
            assertThat(run.getApprovedBy()).isEqualTo(2L);
        }

        @Test
        void rootMayApproveOwnRun_butTheOverrideIsAudited() {
            signIn(1L, true);

            service.approve("RUN-MC");

            assertThat(run.getStatus()).isEqualTo(PayrollRunStatus.APPROVED);
            ArgumentCaptor<com.erp.platform.audit.AuditEvent> cap =
                    ArgumentCaptor.forClass(com.erp.platform.audit.AuditEvent.class);
            verify(audit, org.mockito.Mockito.atLeastOnce()).record(cap.capture());
            assertThat(cap.getAllValues()).anySatisfy(e -> {
                assertThat(e.action()).isEqualTo("ROOT.BYPASS");
                assertThat(e.detail()).containsEntry("rule", "PAYROLL_APPROVE_OWN_RUN");
            });
        }

        @Test
        void posterCannotReverse_someoneElseCan() {
            run.setStatus(PayrollRunStatus.POSTED);
            run.setPostedBy(5L);
            signIn(5L, false);
            assertThatThrownBy(() -> service.reverse("RUN-MC"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("Someone else must reverse this run");
            assertThat(run.getStatus()).isEqualTo(PayrollRunStatus.POSTED);
            verify(outbox, never()).publish(any(), any(), any(), any(), any(), any(), any());

            signIn(6L, false);
            service.reverse("RUN-MC");
            assertThat(run.getStatus()).isEqualTo(PayrollRunStatus.REVERSED);
        }
    }

    // =========================================================================
    // helpers
    // =========================================================================

    /** Build an Employee with payee fields set via reflection (constructor sets companyId/id only). */
    private Employee makeEmployee(PaymentMethod method, String bankAccountNo,
                                   String mobileMoneyNo, String bankName, String bankAccountName) {
        Employee emp = new Employee(10L, null, "EMP-000001", "John", "Doe",
                java.time.LocalDate.of(2020, 1, 1), 1L);
        emp.setPaymentMethod(method);
        emp.setBankAccountNo(bankAccountNo);
        emp.setMobileMoneyNo(mobileMoneyNo);
        emp.setBankName(bankName);
        emp.setBankAccountName(bankAccountName);
        return emp;
    }

    /** Build a PayrollLine with required constructor fields set. */
    private PayrollLine makePayrollLine() {
        PayrollLine line = new PayrollLine(1L, 10L, 2L, "EMP-000001", "John Doe", null, "TZS", 1L);
        return line;
    }

    /** Build a PayrollRun with a known uid and id (set via reflection). */
    private PayrollRun makeRun(String uid, Long companyId) {
        PayrollRun run = new PayrollRun(companyId, null, "PR-0001",
                (short) 2024, (short) 6, java.time.LocalDate.of(2024, 6, 30), 1L);
        setField(run, "id", 999L);
        // Set uid via the protected method on UidEntity
        try {
            Method m = com.erp.platform.common.domain.UidEntity.class
                    .getDeclaredMethod("setUid", String.class);
            m.setAccessible(true);
            m.invoke(run, uid);
        } catch (Exception e) {
            throw new RuntimeException("Could not set uid on PayrollRun", e);
        }
        return run;
    }

    /** Invoke the private snapshotPayee(Employee, PayrollLine) method via reflection. */
    private void invokeSnapshotPayee(Employee emp, PayrollLine line) throws Exception {
        Method m = PayrollRunServiceImpl.class
                .getDeclaredMethod("snapshotPayee", Employee.class, PayrollLine.class);
        m.setAccessible(true);
        m.invoke(service, emp, line);
    }

    /** Set a field value via reflection (handles inherited fields). */
    private static void setField(Object target, String fieldName, Object value) {
        Class<?> clazz = target.getClass();
        while (clazz != null) {
            try {
                Field f = clazz.getDeclaredField(fieldName);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                clazz = clazz.getSuperclass();
            } catch (IllegalAccessException e) {
                throw new RuntimeException("Cannot set field " + fieldName, e);
            }
        }
        throw new RuntimeException("Field not found: " + fieldName);
    }
}
