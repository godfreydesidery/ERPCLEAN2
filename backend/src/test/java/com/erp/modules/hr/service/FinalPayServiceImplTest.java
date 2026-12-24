package com.erp.modules.hr.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.hr.domain.dto.ConfirmFinalPayRequest;
import com.erp.modules.hr.domain.dto.FinalPayDto;
import com.erp.modules.hr.domain.dto.FinalPayLineDto;
import com.erp.modules.hr.domain.entity.Employee;
import com.erp.modules.hr.domain.entity.EmployeeLoan;
import com.erp.modules.hr.domain.entity.EmployeeRecurringItem;
import com.erp.modules.hr.domain.entity.EmploymentContract;
import com.erp.modules.hr.domain.entity.LeaveType;
import com.erp.modules.hr.domain.entity.PayComponent;
import com.erp.modules.hr.domain.entity.PayrollRun;
import com.erp.modules.hr.domain.enums.ContractType;
import com.erp.modules.hr.domain.enums.EmploymentStatus;
import com.erp.modules.hr.domain.enums.FinalPayKind;
import com.erp.modules.hr.domain.enums.LeaveAccrualMethod;
import com.erp.modules.hr.domain.enums.LoanStatus;
import com.erp.modules.hr.domain.enums.PayComponentBasis;
import com.erp.modules.hr.domain.enums.PayComponentKind;
import com.erp.modules.hr.domain.enums.PayrollRunStatus;
import com.erp.modules.hr.repository.EmployeeLoanRepository;
import com.erp.modules.hr.repository.EmployeeRecurringItemRepository;
import com.erp.modules.hr.repository.EmployeeRepository;
import com.erp.modules.hr.repository.EmploymentContractRepository;
import com.erp.modules.hr.repository.LeaveRequestRepository;
import com.erp.modules.hr.repository.LeaveTypeRepository;
import com.erp.modules.hr.repository.PayComponentRepository;
import com.erp.modules.hr.repository.PayrollRunRepository;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * G-39 final-pay suggestions. Worked example used throughout: hired 1 Mar 2020, last day
 * 12 Jun 2024 (4 completed years), basic 1,000,000 a month.
 */
class FinalPayServiceImplTest {

    private EmployeeRepository employees;
    private EmploymentContractRepository contracts;
    private EmployeeLoanRepository loans;
    private LeaveTypeRepository leaveTypes;
    private LeaveRequestRepository leaveRequests;
    private PayComponentRepository payComponents;
    private EmployeeRecurringItemRepository recurringItems;
    private PayrollRunRepository runs;
    private FinalPayServiceImpl service;
    private Employee leaver;

    @BeforeEach
    void setUp() {
        employees = mock(EmployeeRepository.class);
        contracts = mock(EmploymentContractRepository.class);
        loans = mock(EmployeeLoanRepository.class);
        leaveTypes = mock(LeaveTypeRepository.class);
        leaveRequests = mock(LeaveRequestRepository.class);
        payComponents = mock(PayComponentRepository.class);
        recurringItems = mock(EmployeeRecurringItemRepository.class);
        runs = mock(PayrollRunRepository.class);
        service = new FinalPayServiceImpl(employees, contracts, loans, leaveTypes, leaveRequests,
                payComponents, recurringItems, runs, mock(ScopeGuard.class), mock(AuditService.class));
        RequestContext.set(new RequestContext.Principal(4L, "hr", false, 10L, null, null));

        leaver = new Employee(10L, null, "EMP-22", "Asha", "Juma", LocalDate.of(2020, 3, 1), 1L);
        setField(leaver, "id", 22L);
        setUid(leaver, "EMP-UID");
        leaver.setStatus(EmploymentStatus.TERMINATED);
        leaver.setTerminationDate(LocalDate.of(2024, 6, 12));
        when(employees.findByUid("EMP-UID")).thenReturn(Optional.of(leaver));

        EmploymentContract c = new EmploymentContract(10L, 22L, ContractType.PERMANENT,
                new BigDecimal("1000000"), "TZS", LocalDate.of(2020, 3, 1), null, 1L);
        when(contracts.findByCompanyIdAndEmployeeId(10L, 22L)).thenReturn(List.of(c));
        when(leaveTypes.findByCompanyIdAndCode(10L, "ANNUAL")).thenReturn(Optional.of(new LeaveType(10L,
                "ANNUAL", "Annual Leave", true, new BigDecimal("28"), LeaveAccrualMethod.ANNUAL_GRANT, 1L)));
        when(leaveRequests.sumApprovedDaysOfTypeStartingBetween(10L, 22L, "ANNUAL",
                LocalDate.of(2024, 3, 1), LocalDate.of(2024, 6, 12))).thenReturn(new BigDecimal("3"));
        EmployeeLoan loan = new EmployeeLoan(10L, 22L, "LN-9", new BigDecimal("500000"),
                new BigDecimal("50000"), 77L, LocalDate.of(2024, 1, 1), "TZS", 1L);
        loan.setStatus(LoanStatus.ACTIVE);
        when(loans.findActiveWithBalance(10L, 22L)).thenReturn(List.of(loan));
    }

    @AfterEach
    void clear() {
        RequestContext.clear();
    }

    private static FinalPayLineDto line(FinalPayDto dto, FinalPayKind kind) {
        return dto.lines().stream().filter(l -> l.kind() == kind).findFirst().orElseThrow();
    }

    @Test
    void employerTermination_withoutNotice_suggestsAllThree() {
        FinalPayDto dto = service.suggest("EMP-UID", false, false, false);

        assertThat(dto.completedYears()).isEqualTo(4);
        assertThat(dto.finalPeriod()).isEqualTo("2024-06");
        assertThat(dto.canConfirm()).isTrue();
        assertThat(dto.outstandingLoanTotal()).isEqualByComparingTo("500000");

        // ELRA s.41: 28 days × 1,000,000 × 12 ÷ 365
        FinalPayLineDto notice = line(dto, FinalPayKind.NOTICE_PAY);
        assertThat(notice.applicable()).isTrue();
        assertThat(notice.days()).isEqualByComparingTo("28");
        assertThat(notice.amount()).isEqualByComparingTo("920548");

        // leave year from 1 Mar 2024: 28 × 104/365 = 7.98 earned − 3 taken = 4.98 × 1,000,000 ÷ 22
        FinalPayLineDto leave = line(dto, FinalPayKind.LEAVE_ENCASHMENT);
        assertThat(leave.days()).isEqualByComparingTo("4.98");
        assertThat(leave.amount()).isEqualByComparingTo("226364");

        // ELRA s.42: 7 days × 4 years = 28 days
        FinalPayLineDto severance = line(dto, FinalPayKind.SEVERANCE);
        assertThat(severance.applicable()).isTrue();
        assertThat(severance.days()).isEqualByComparingTo("28");
        assertThat(severance.amount()).isEqualByComparingTo("920548");
    }

    @Test
    void resignation_owesOnlyTheLeave() {
        FinalPayDto dto = service.suggest("EMP-UID", false, true, false);
        assertThat(line(dto, FinalPayKind.NOTICE_PAY).applicable()).isFalse();
        assertThat(line(dto, FinalPayKind.NOTICE_PAY).amount()).isEqualByComparingTo("0");
        assertThat(line(dto, FinalPayKind.SEVERANCE).applicable()).isFalse();
        assertThat(line(dto, FinalPayKind.LEAVE_ENCASHMENT).amount()).isEqualByComparingTo("226364");
    }

    @Test
    void misconduct_hasNoSeverance_andServedNotice_hasNoNoticePay() {
        FinalPayDto dto = service.suggest("EMP-UID", true, false, true);
        assertThat(line(dto, FinalPayKind.SEVERANCE).basis()).contains("misconduct");
        assertThat(line(dto, FinalPayKind.NOTICE_PAY).basis()).contains("Notice was served");
    }

    @Test
    void underTwelveMonths_hasNoSeverance_andSevenDaysNoticeInTheFirstMonth() {
        leaver.setTerminationDate(LocalDate.of(2020, 3, 20)); // 20 days in
        when(contracts.findByCompanyIdAndEmployeeId(10L, 22L)).thenReturn(List.of(new EmploymentContract(10L, 22L,
                ContractType.PERMANENT, new BigDecimal("1000000"), "TZS", LocalDate.of(2020, 3, 1), null, 1L)));

        FinalPayDto dto = service.suggest("EMP-UID", false, false, false);

        assertThat(line(dto, FinalPayKind.SEVERANCE).applicable()).isFalse();
        assertThat(line(dto, FinalPayKind.NOTICE_PAY).days()).isEqualByComparingTo("7");
    }

    @Test
    void severanceIsCappedAtTenYears() {
        leaver.setTerminationDate(LocalDate.of(2034, 6, 12)); // 14 completed years
        FinalPayDto dto = service.suggest("EMP-UID", false, false, false);
        assertThat(line(dto, FinalPayKind.SEVERANCE).days()).isEqualByComparingTo("70");
    }

    @Test
    void employeeWhoHasNotLeft_isRefused() {
        leaver.setStatus(EmploymentStatus.ACTIVE);
        assertThatThrownBy(() -> service.suggest("EMP-UID", false, false, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("has not left yet");
    }

    @Test
    void confirm_replacesEarlierLines_withOneOffEarningsForTheFinalMonth() {
        PayComponent pc = new PayComponent(10L, "NOTICE", "Notice pay", PayComponentKind.EARNING,
                PayComponentBasis.FIXED, 99L, true, false, 1L);
        setField(pc, "id", 8L);
        when(payComponents.findByUid("PC-UID")).thenReturn(Optional.of(pc));
        EmployeeRecurringItem earlier = new EmployeeRecurringItem(10L, 22L, 8L, new BigDecimal("1"),
                LocalDate.of(2024, 6, 1), LocalDate.of(2024, 7, 31), 4L);
        earlier.setNote(FinalPayNotes.noteFor(FinalPayKind.NOTICE_PAY));
        EmployeeRecurringItem housing = new EmployeeRecurringItem(10L, 22L, 9L, new BigDecimal("50000"),
                LocalDate.of(2020, 3, 1), null, 1L);
        when(recurringItems.findByCompanyIdAndEmployeeId(10L, 22L)).thenReturn(List.of(earlier, housing));

        service.confirm("EMP-UID", new ConfirmFinalPayRequest(List.of(
                new ConfirmFinalPayRequest.Line(FinalPayKind.NOTICE_PAY, "PC-UID", new BigDecimal("920548"))),
                false, false, false));

        verify(recurringItems).deleteAll(List.of(earlier)); // the housing allowance is untouched
        ArgumentCaptor<EmployeeRecurringItem> cap = ArgumentCaptor.forClass(EmployeeRecurringItem.class);
        verify(recurringItems).save(cap.capture());
        EmployeeRecurringItem saved = cap.getValue();
        assertThat(saved.getAmountOrPercent()).isEqualByComparingTo("920548");
        assertThat(saved.getEffectiveFrom()).isEqualTo(LocalDate.of(2024, 6, 1));
        assertThat(saved.getEffectiveTo()).isEqualTo(LocalDate.of(2024, 7, 31));
        assertThat(FinalPayNotes.kindOf(saved)).contains(FinalPayKind.NOTICE_PAY);
        assertThat(saved.getCreatedBy()).isEqualTo(4L);
    }

    @Test
    void confirm_afterTheFinalPayrollIsPosted_isRefused() {
        PayrollRun posted = new PayrollRun(10L, null, "PR-6", (short) 2024, (short) 6,
                LocalDate.of(2024, 6, 30), 1L);
        posted.setStatus(PayrollRunStatus.POSTED);
        when(runs.findActiveForPeriod(eq(10L), anyShort(), anyShort())).thenReturn(List.of(posted));

        assertThatThrownBy(() -> service.confirm("EMP-UID", new ConfirmFinalPayRequest(List.of(), false, false, false)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("June 2024 is already posted");
        verify(recurringItems, never()).save(any());
    }

    @Test
    void confirm_withADeductionComponent_isRefused() {
        PayComponent deduction = new PayComponent(10L, "SACCO", "Sacco", PayComponentKind.DEDUCTION,
                PayComponentBasis.FIXED, 99L, false, false, 1L);
        when(payComponents.findByUid("PC-DED")).thenReturn(Optional.of(deduction));

        assertThatThrownBy(() -> service.confirm("EMP-UID", new ConfirmFinalPayRequest(List.of(
                new ConfirmFinalPayRequest.Line(FinalPayKind.SEVERANCE, "PC-DED", new BigDecimal("1"))),
                false, false, false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("earning pay component");
        verify(recurringItems, never()).save(any());
    }

    private static void setField(Object target, String name, Object value) {
        Class<?> c = target.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        }
        throw new RuntimeException("Field not found: " + name);
    }

    private static void setUid(Object target, String uid) {
        try {
            Method m = com.erp.platform.common.domain.UidEntity.class.getDeclaredMethod("setUid", String.class);
            m.setAccessible(true);
            m.invoke(target, uid);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
