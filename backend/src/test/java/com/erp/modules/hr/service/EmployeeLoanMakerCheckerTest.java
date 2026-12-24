package com.erp.modules.hr.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.gl.repository.ChartOfAccountRepository;
import com.erp.modules.hr.domain.entity.Employee;
import com.erp.modules.hr.domain.entity.EmployeeLoan;
import com.erp.modules.hr.domain.enums.LoanStatus;
import com.erp.modules.hr.repository.EmployeeLoanRepository;
import com.erp.modules.hr.repository.EmployeeRepository;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

/** G-31: a loan needs a second person — not the one who recorded it, never the borrower. */
class EmployeeLoanMakerCheckerTest {

    private EmployeeLoanRepository loans;
    private EmployeeRepository employees;
    private AuditService audit;
    private EmployeeLoanServiceImpl service;
    private EmployeeLoan loan;
    private Employee borrower;

    @BeforeEach
    void setUp() {
        loans = mock(EmployeeLoanRepository.class);
        employees = mock(EmployeeRepository.class);
        audit = mock(AuditService.class);
        service = new EmployeeLoanServiceImpl(loans, employees, mock(ChartOfAccountRepository.class),
                mock(HrNumberGenerator.class), mock(ScopeGuard.class), audit);

        loan = new EmployeeLoan(10L, 5L, "LN-1", new BigDecimal("300000"), new BigDecimal("50000"),
                77L, LocalDate.of(2024, 6, 1), "TZS", 1L); // recorded by user 1
        setField(loan, "id", 300L);
        setUid(loan, "LOAN-UID");
        when(loans.findByUid("LOAN-UID")).thenReturn(Optional.of(loan));

        borrower = new Employee(10L, null, "EMP-5", "Neema", "Kileo", LocalDate.of(2020, 1, 1), 1L);
        setField(borrower, "id", 5L);
        borrower.setUserId(7L); // the borrower signs in as user 7
        when(employees.findByCompanyIdAndId(10L, 5L)).thenReturn(Optional.of(borrower));
        when(employees.findById(5L)).thenReturn(Optional.of(borrower));
    }

    @AfterEach
    void clear() {
        RequestContext.clear();
    }

    private void signIn(long userId, boolean root) {
        RequestContext.set(new RequestContext.Principal(userId, "u" + userId, root, 10L, null, null));
    }

    @Test
    void whoeverRecordedTheLoanCannotApproveIt() {
        signIn(1L, false);
        assertThatThrownBy(() -> service.approve("LOAN-UID"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Someone else must approve this loan");
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.PENDING);
    }

    @Test
    void borrowerCannotApproveTheirOwnLoan() {
        signIn(7L, false);
        assertThatThrownBy(() -> service.approve("LOAN-UID"))
                .isInstanceOf(ConflictException.class)
                .hasMessage("You cannot approve a loan to yourself. Ask another HR user to approve it.");
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.PENDING);
    }

    @Test
    void secondPersonApproves() {
        signIn(2L, false);
        service.approve("LOAN-UID");
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.ACTIVE);
        assertThat(loan.getApprovedBy()).isEqualTo(2L);
    }

    @Test
    void rootOverrideIsAllowedButAudited() {
        signIn(7L, true);
        service.approve("LOAN-UID");
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.ACTIVE);
        ArgumentCaptor<com.erp.platform.audit.AuditEvent> cap =
                ArgumentCaptor.forClass(com.erp.platform.audit.AuditEvent.class);
        Mockito.verify(audit, Mockito.atLeastOnce()).record(cap.capture());
        assertThat(cap.getAllValues()).anySatisfy(e -> {
            assertThat(e.action()).isEqualTo("ROOT.BYPASS");
            assertThat(e.detail()).containsEntry("rule", "LOAN_APPROVE_OWN_LOAN");
        });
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
