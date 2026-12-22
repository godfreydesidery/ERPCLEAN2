package com.erp.modules.hr.service;

import com.erp.modules.hr.domain.dto.PayslipDto;
import com.erp.modules.hr.domain.dto.PayslipPrintDto;
import com.erp.modules.hr.domain.dto.PayslipPrintDto.Item;
import com.erp.modules.hr.domain.entity.Employee;
import com.erp.modules.hr.domain.entity.Payslip;
import com.erp.modules.hr.domain.entity.PayrollLine;
import com.erp.modules.hr.domain.entity.PayrollLineItem;
import com.erp.modules.hr.domain.entity.PayrollRun;
import com.erp.modules.hr.repository.EmployeeRepository;
import com.erp.modules.hr.repository.PayrollLineItemRepository;
import com.erp.modules.hr.repository.PayrollLineRepository;
import com.erp.modules.hr.repository.PayrollRunRepository;
import com.erp.modules.hr.repository.PayslipRepository;
import com.erp.platform.common.repository.Lookups;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PayslipServiceImpl implements PayslipService {

    private final PayslipRepository    payslips;
    private final PayrollRunRepository runs;
    private final EmployeeRepository   employees;
    private final ScopeGuard           scopeGuard;
    private final PayrollLineRepository     lines;
    private final PayrollLineItemRepository lineItems;

    public PayslipServiceImpl(PayslipRepository payslips,
                               PayrollRunRepository runs,
                               EmployeeRepository employees,
                               ScopeGuard scopeGuard,
                               PayrollLineRepository lines,
                               PayrollLineItemRepository lineItems) {
        this.payslips   = payslips;
        this.runs       = runs;
        this.employees  = employees;
        this.scopeGuard = scopeGuard;
        this.lines      = lines;
        this.lineItems  = lineItems;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PayslipDto> listByPayrollRunUid(String runUid) {
        PayrollRun run = Lookups.orNotFound(runs.findByUid(runUid), "PayrollRun", runUid);
        scopeGuard.assertCanActIn(RequestContext.get(), run.getCompanyId());

        return payslips.findByPayrollRunId(run.getId()).stream()
                .map(this::toDto)
                .sorted(Comparator.comparing(PayslipDto::employeeName,
                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PayslipDto getByUid(String uid) {
        Payslip slip = Lookups.orNotFound(payslips.findByUid(uid), "Payslip", uid);
        scopeGuard.assertCanActIn(RequestContext.get(), slip.getCompanyId());
        return toDto(slip);
    }

    @Override
    @Transactional(readOnly = true)
    public PayslipPrintDto printByUid(String uid) {
        Payslip slip = Lookups.orNotFound(payslips.findByUid(uid), "Payslip", uid);
        Long companyId = slip.getCompanyId();
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        PayslipDto dto = toDto(slip);

        // Company-scoped reads keyed on the LOADED payslip, never a caller-supplied id.
        PayrollRun run = runs.findByCompanyIdAndId(companyId, slip.getPayrollRunId()).orElse(null);
        PayrollLine line = slip.getPayrollLineId() == null ? null
                : lines.findByCompanyIdAndId(companyId, slip.getPayrollLineId()).orElse(null);
        List<PayrollLineItem> items = line == null ? List.of()
                : lineItems.findByPayrollLineIdOrderByItemKindAscLabelAsc(line.getId());

        List<Item> earnings = new ArrayList<>();
        List<Item> deductions = new ArrayList<>();
        if (line != null) {
            addIfNonZero(deductions, "PAYE", line.getPayeAmount());
            addIfNonZero(deductions, "NSSF (Employee)", line.getNssfEmployeeAmount());
            addIfNonZero(deductions, "HESLB", line.getHeslbAmount());
        }
        for (PayrollLineItem i : items) {
            if ("EARNING".equals(i.getItemKind())) {
                earnings.add(new Item(i.getLabel(), i.getAmount()));
            } else if ("DEDUCTION".equals(i.getItemKind())) {
                // Voluntary deductions and loan repayments, labelled as the run recorded them.
                deductions.add(new Item(i.getLabel(), i.getAmount()));
            }
        }
        List<Item> employer = new ArrayList<>();
        if (line != null) {
            addIfNonZero(employer, "NSSF (Employer)", line.getNssfEmployerAmount());
            addIfNonZero(employer, "WCF", line.getWcfEmployerAmount());
            addIfNonZero(employer, "SDL", line.getSdlEmployerAmount());
        }

        return new PayslipPrintDto(
                companyId, slip.getUid(), slip.getPayslipNumber(), slip.getPayDate(),
                run == null ? null : run.getPeriodYear(),
                run == null ? null : run.getPeriodMonth(),
                run == null ? null : run.getRunNumber(),
                run == null || run.getStatus() == null ? null : run.getStatus().name(),
                line != null && line.getEmployeeName() != null ? line.getEmployeeName() : dto.employeeName(),
                line != null && line.getEmployeeNumber() != null ? line.getEmployeeNumber() : dto.employeeNumber(),
                line == null ? null : line.getDepartmentName(),
                line == null || line.getCurrency() == null ? null : line.getCurrency().value(),
                line == null ? null : line.getPayeeMethod(),
                line == null ? null : line.getPayeeBankName(),
                List.copyOf(earnings), slip.getGrossAmount(),
                List.copyOf(deductions), slip.getDeductionAmount(), slip.getNetAmount(),
                List.copyOf(employer), slip.getEmployerCostAmount(),
                slip.getYtdGross(), slip.getYtdPaye(), slip.getYtdNssfEmployee(), slip.getYtdNet());
    }

    private static void addIfNonZero(List<Item> out, String label, BigDecimal amount) {
        if (amount != null && amount.signum() != 0) {
            out.add(new Item(label, amount));
        }
    }

    // --- private helpers ---

    private PayslipDto toDto(Payslip s) {
        Employee emp = employees.findById(s.getEmployeeId()).orElse(null);
        String employeeName   = emp != null ? emp.getFullName() : null;
        String employeeNumber = emp != null ? emp.getEmployeeNumber() : null;

        return new PayslipDto(s.getId(), s.getUid(), s.getCompanyId(), s.getPayrollRunId(),
                s.getPayrollLineId(), s.getEmployeeId(), s.getPayslipNumber(), s.getPayDate(),
                s.getGrossAmount(), s.getDeductionAmount(), s.getNetAmount(), s.getEmployerCostAmount(),
                s.getYtdGross(), s.getYtdPaye(), s.getYtdNssfEmployee(), s.getYtdNet(),
                employeeName, employeeNumber);
    }
}
