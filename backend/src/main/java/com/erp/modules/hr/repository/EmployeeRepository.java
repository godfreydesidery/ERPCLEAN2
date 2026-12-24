package com.erp.modules.hr.repository;

import com.erp.modules.hr.domain.entity.Employee;
import com.erp.modules.hr.domain.enums.EmploymentStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {

    Optional<Employee> findByUid(String uid);

    @Query("SELECT e.companyId FROM Employee e WHERE e.uid = :uid")
    Optional<Long> findCompanyIdByUid(String uid);

    Page<Employee> findByCompanyId(Long companyId, Pageable pageable);

    List<Employee> findByCompanyIdAndStatus(Long companyId, EmploymentStatus status);

    Optional<Employee> findByCompanyIdAndUserId(Long companyId, Long userId);

    /** Company-scoped by-id read (tenant isolation — never a bare findById). */
    Optional<Employee> findByCompanyIdAndId(Long companyId, Long id);

    /**
     * G-39: leavers who still belong on a payroll — terminated on or after the given date (the
     * first day of the pay period), so their last month is paid and later months are not.
     */
    List<Employee> findByCompanyIdAndStatusAndTerminationDateGreaterThanEqual(
            Long companyId, EmploymentStatus status, java.time.LocalDate onOrAfter);

    boolean existsByCompanyIdAndEmployeeNumber(Long companyId, String employeeNumber);

    long countByCompanyId(Long companyId);
}
