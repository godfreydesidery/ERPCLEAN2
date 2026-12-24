package com.erp.modules.hr.repository;

import com.erp.modules.hr.domain.entity.EmployeeLoanInstallment;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface EmployeeLoanInstallmentRepository extends JpaRepository<EmployeeLoanInstallment, Long> {

    Optional<EmployeeLoanInstallment> findByUid(String uid);

    @Query("SELECT i.companyId FROM EmployeeLoanInstallment i WHERE i.uid = :uid")
    Optional<Long> findCompanyIdByUid(String uid);

    List<EmployeeLoanInstallment> findByEmployeeLoanIdOrderByInstallmentNoAsc(Long employeeLoanId);

    /** Installments a payroll run took off loans, in a given status (post/reverse idempotency). */
    List<EmployeeLoanInstallment> findByCompanyIdAndDeductedInRunUidAndStatus(
            Long companyId, String deductedInRunUid, com.erp.modules.hr.domain.enums.LoanInstallmentStatus status);

    /** Highest installment number used on a loan (null when none) — next number is this + 1. */
    @Query("SELECT MAX(i.installmentNo) FROM EmployeeLoanInstallment i "
            + "WHERE i.companyId = :companyId AND i.employeeLoanId = :employeeLoanId")
    Short maxInstallmentNo(Long companyId, Long employeeLoanId);

    @Query("SELECT i FROM EmployeeLoanInstallment i WHERE i.employeeLoanId = :employeeLoanId " +
           "AND i.status = com.erp.modules.hr.domain.enums.LoanInstallmentStatus.PENDING " +
           "ORDER BY i.installmentNo ASC")
    List<EmployeeLoanInstallment> findUnpaidByLoanId(Long employeeLoanId);
}
