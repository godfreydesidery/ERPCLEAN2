package com.erp.modules.hr.service;

import com.erp.modules.hr.domain.dto.ContractDto;
import com.erp.modules.hr.domain.dto.CreateContractRequest;
import com.erp.modules.hr.domain.dto.TerminateContractRequest;
import com.erp.modules.hr.domain.entity.Employee;
import com.erp.modules.hr.domain.entity.EmploymentContract;
import com.erp.modules.hr.domain.enums.EmploymentStatus;
import com.erp.modules.hr.repository.EmployeeRepository;
import com.erp.modules.hr.repository.EmploymentContractRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.money.CurrencyCode;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ContractServiceImpl implements ContractService {

    private final EmploymentContractRepository contracts;
    private final EmployeeRepository employees;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;

    public ContractServiceImpl(EmploymentContractRepository contracts,
                                EmployeeRepository employees,
                                ScopeGuard scopeGuard,
                                AuditService audit) {
        this.contracts  = contracts;
        this.employees  = employees;
        this.scopeGuard = scopeGuard;
        this.audit      = audit;
    }

    @Override
    public ContractDto create(CreateContractRequest req) {
        RequestContext.Principal p = RequestContext.get();
        Long companyId = p.companyId();
        scopeGuard.assertCanActIn(p, companyId);

        // Validate that there is no other active contract for this employee
        // employeeId must be passed via URL (service call comes from controller)
        throw new UnsupportedOperationException("Call createForEmployee instead.");
    }

    /** Use this instead — controller passes employeeUid separately. */
    @Transactional
    public ContractDto createForEmployee(String employeeUid, CreateContractRequest req) {
        RequestContext.Principal p = RequestContext.get();
        Employee emp = employees.findByUid(employeeUid)
                .orElseThrow(() -> NotFoundException.of("Employee", employeeUid));
        scopeGuard.assertCanActIn(p, emp.getCompanyId());

        if (contracts.findByCompanyIdAndEmployeeIdAndActiveTrue(emp.getCompanyId(), emp.getId()).isPresent()) {
            throw new ConflictException("Employee already has an active contract.");
        }

        if (req.endDate() != null && req.endDate().isBefore(req.startDate())) {
            throw new IllegalArgumentException("endDate must be on or after startDate");
        }

        EmploymentContract c = new EmploymentContract(
                emp.getCompanyId(), emp.getId(), req.contractType(),
                req.baseSalaryAmount(), "TZS",
                req.startDate(), req.endDate(), p.userId());
        c.setPayeResident(req.payeResident());
        c.setNssfMember(req.nssfMember());
        c.setHeslbBorrower(req.heslbBorrower());
        c.setWcfCovered(req.wcfCovered());
        c.setSdlCounted(req.sdlCounted());
        contracts.save(c);

        audit.record(AuditEvent.of(AuditActions.HR_CONTRACT_CREATE, "employment_contracts", c.getId(), null));
        return toDto(c);
    }

    @Override
    @Transactional(readOnly = true)
    public ContractDto getByUid(String uid) {
        EmploymentContract c = requireByUid(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), c.getCompanyId());
        return toDto(c);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ContractDto> listByEmployee(Long companyId, Long employeeId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return contracts.findByCompanyIdAndEmployeeId(companyId, employeeId)
                .stream().map(this::toDto).toList();
    }

    @Override
    public void terminate(String uid) {
        EmploymentContract c = requireByUid(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), c.getCompanyId());
        // D4: reject re-termination of an already-inactive/terminated contract
        if (!c.isActive()) {
            throw new ConflictException("Contract is already terminated.");
        }
        c.setActive(false);
        c.setUpdatedAt(Instant.now());
        c.setUpdatedBy(RequestContext.get().userId());

        // HR-5: if the employee now has no remaining active contract, mark the employee
        // as TERMINATED so the leave-submit guard (and any other status guards) will fire.
        boolean hasOtherActiveContract = contracts
                .findByCompanyIdAndEmployeeIdAndActiveTrue(c.getCompanyId(), c.getEmployeeId())
                .isPresent();
        if (!hasOtherActiveContract) {
            employees.findById(c.getEmployeeId()).ifPresent(emp -> {
                emp.setStatus(EmploymentStatus.TERMINATED);
                // G-39: no date given here, so today is the last day — the leaver stays on this
                // month's payroll (pro-rated) instead of dropping out of it.
                if (emp.getTerminationDate() == null) {
                    emp.setTerminationDate(LocalDate.now());
                }
                emp.setUpdatedAt(Instant.now());
                emp.setUpdatedBy(RequestContext.get().userId());
            });
        }

        audit.record(AuditEvent.of(AuditActions.HR_CONTRACT_TERMINATE, "employment_contracts", c.getId(), null));
    }

    @Override
    public void terminate(String uid, TerminateContractRequest req) {
        RequestContext.Principal p = RequestContext.get();
        EmploymentContract c = requireByUid(uid);
        scopeGuard.assertCanActIn(p, c.getCompanyId());
        if (!c.isActive()) {
            throw new ConflictException("Contract is already terminated.");
        }
        Employee emp = employees.findByCompanyIdAndId(c.getCompanyId(), c.getEmployeeId())
                .orElseThrow(() -> NotFoundException.of("Employee", c.getEmployeeId().toString()));
        LocalDate lastDay = req != null && req.terminationDate() != null
                ? req.terminationDate() : LocalDate.now();
        if (lastDay.isBefore(c.getStartDate()) || lastDay.isBefore(emp.getHireDate())) {
            throw new IllegalArgumentException(
                    "The last working day cannot be before the employee was hired or the contract started.");
        }
        String reason = req == null || req.reason() == null || req.reason().isBlank()
                ? null : req.reason().trim();

        Instant now = Instant.now();
        c.setActive(false);
        c.setEndDate(lastDay);
        c.setUpdatedAt(now);
        c.setUpdatedBy(p.userId());

        // HR-5: no other active contract → the employee has left. G-39: record the last day, which
        // keeps them on that month's payroll (pro-rated) and off every later one.
        boolean hasOtherActiveContract = contracts
                .findByCompanyIdAndEmployeeIdAndActiveTrue(c.getCompanyId(), c.getEmployeeId())
                .isPresent();
        if (!hasOtherActiveContract) {
            emp.setStatus(EmploymentStatus.TERMINATED);
            emp.setTerminationDate(lastDay);
            if (reason != null) {
                emp.setTerminationReason(reason);
            }
            emp.setUpdatedAt(now);
            emp.setUpdatedBy(p.userId());
        }

        audit.record(AuditEvent.of(AuditActions.HR_CONTRACT_TERMINATE, "employment_contracts", c.getId(), c.getUid())
                .detail(Map.of("terminationDate", lastDay.toString(),
                        "employeeTerminated", !hasOtherActiveContract)));
    }

    private EmploymentContract requireByUid(String uid) {
        return contracts.findByUid(uid)
                .orElseThrow(() -> NotFoundException.of("EmploymentContract", uid));
    }

    private ContractDto toDto(EmploymentContract c) {
        return new ContractDto(c.getId(), c.getUid(), c.getCompanyId(), c.getEmployeeId(),
                c.getContractType(), c.getBaseSalaryAmount(), CurrencyCode.value(c.getCurrency()), c.getPayFrequency(),
                c.getStartDate(), c.getEndDate(),
                c.isPayeResident(), c.isNssfMember(), c.isHeslbBorrower(),
                c.isWcfCovered(), c.isSdlCounted(), c.isActive(),
                c.getProbationMonths(), c.getNoticePeriodDays(), c.getWorkingHoursPerDay(),
                c.getWorkingDaysPerWeek(), c.getJobGrade(), c.getSignedDocumentRef());
    }
}
