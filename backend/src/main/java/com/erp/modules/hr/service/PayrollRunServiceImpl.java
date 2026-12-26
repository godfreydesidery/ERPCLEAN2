package com.erp.modules.hr.service;

import com.erp.modules.cashbank.domain.dto.RecordDirectEntryRequest;
import com.erp.modules.cashbank.domain.enums.CashTxnDirection;
import com.erp.modules.cashbank.service.CashDirectEntryService;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.hr.domain.dto.CreatePayrollRunRequest;
import com.erp.modules.iam.service.UserLookupService;
import com.erp.modules.hr.domain.dto.DisburseRequest;
import com.erp.modules.hr.domain.dto.PayrollLineDto;
import com.erp.modules.hr.domain.dto.PayrollRunDto;
import com.erp.modules.hr.domain.entity.Department;
import com.erp.modules.hr.domain.entity.Employee;
import com.erp.modules.hr.domain.entity.EmployeeLoan;
import com.erp.modules.hr.domain.entity.EmployeeLoanInstallment;
import com.erp.modules.hr.domain.entity.EmployeeRecurringItem;
import com.erp.modules.hr.domain.entity.EmploymentContract;
import com.erp.modules.hr.domain.entity.PayComponent;
import com.erp.modules.hr.domain.entity.PayrollLine;
import com.erp.modules.hr.domain.entity.PayrollLineItem;
import com.erp.modules.hr.domain.entity.PayrollRun;
import com.erp.modules.hr.domain.entity.PayrollStatutorySnapshot;
import com.erp.modules.hr.domain.entity.Payslip;
import com.erp.modules.hr.domain.enums.EmploymentStatus;
import com.erp.modules.hr.domain.enums.LoanInstallmentStatus;
import com.erp.modules.hr.domain.enums.LoanStatus;
import com.erp.modules.hr.domain.enums.PayComponentBasis;
import com.erp.modules.hr.domain.enums.PayComponentKind;
import com.erp.modules.hr.domain.enums.PaymentMethod;
import com.erp.modules.hr.domain.enums.PayrollLineStatus;
import com.erp.modules.hr.domain.enums.PayrollRunStatus;
import com.erp.modules.hr.domain.event.PayrollFinalisedPayload;
import com.erp.modules.hr.domain.event.PayrollReversedPayload;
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
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.money.CurrencyCode;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.MakerChecker;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PayrollRunServiceImpl implements PayrollRunService {

    private final PayrollRunRepository                runs;
    private final PayrollLineRepository               lines;
    private final PayrollLineItemRepository           lineItems;
    private final PayrollStatutorySnapshotRepository  snapshots;
    private final PayslipRepository                   payslips;
    private final EmployeeRepository                  employees;
    private final EmploymentContractRepository        contracts;
    private final EmployeeRecurringItemRepository     recurringItems;
    private final EmployeeLoanRepository              loans;
    private final PayComponentRepository              payComponents;
    private final DepartmentRepository                departments;
    private final LeaveRequestRepository              leaveRequests;
    private final StatutoryCalculator                 calculator;
    private final HrNumberGenerator                   numberGenerator;
    private final OutboxPublisher                     outbox;
    private final ScopeGuard                          scopeGuard;
    private final AuditService                        audit;
    private final CashDirectEntryService              cashDirectEntryService;
    private final GLConfigResolver                    glConfigResolver;
    private final CompanyRepository                   companies;
    private final EmployeeLoanInstallmentRepository   loanInstallments;
    private final UserLookupService                   userLookup;

    /** Default working days per month (MONTHLY pay frequency, FR-HR-13). */
    private static final int DEFAULT_PERIOD_WORKING_DAYS = 22;

    public PayrollRunServiceImpl(PayrollRunRepository runs,
                                  PayrollLineRepository lines,
                                  PayrollLineItemRepository lineItems,
                                  PayrollStatutorySnapshotRepository snapshots,
                                  PayslipRepository payslips,
                                  EmployeeRepository employees,
                                  EmploymentContractRepository contracts,
                                  EmployeeRecurringItemRepository recurringItems,
                                  EmployeeLoanRepository loans,
                                  PayComponentRepository payComponents,
                                  DepartmentRepository departments,
                                  LeaveRequestRepository leaveRequests,
                                  StatutoryCalculator calculator,
                                  HrNumberGenerator numberGenerator,
                                  OutboxPublisher outbox,
                                  ScopeGuard scopeGuard,
                                  AuditService audit,
                                  CashDirectEntryService cashDirectEntryService,
                                  GLConfigResolver glConfigResolver,
                                  CompanyRepository companies,
                                  EmployeeLoanInstallmentRepository loanInstallments,
                                  UserLookupService userLookup) {
        this.userLookup           = userLookup;
        this.runs                 = runs;
        this.lines                = lines;
        this.lineItems            = lineItems;
        this.snapshots            = snapshots;
        this.payslips             = payslips;
        this.employees            = employees;
        this.contracts            = contracts;
        this.recurringItems       = recurringItems;
        this.loans                = loans;
        this.payComponents        = payComponents;
        this.departments          = departments;
        this.leaveRequests        = leaveRequests;
        this.calculator           = calculator;
        this.numberGenerator      = numberGenerator;
        this.outbox               = outbox;
        this.scopeGuard           = scopeGuard;
        this.audit                = audit;
        this.cashDirectEntryService = cashDirectEntryService;
        this.glConfigResolver     = glConfigResolver;
        this.companies            = companies;
        this.loanInstallments     = loanInstallments;
    }

    @Override
    public PayrollRunDto create(CreatePayrollRunRequest req) {
        RequestContext.Principal p = RequestContext.get();
        Long companyId = p.companyId();
        scopeGuard.assertCanActIn(p, companyId);

        if (!runs.findActiveForPeriod(companyId, req.periodYear(), req.periodMonth()).isEmpty()) {
            throw new ConflictException("Active payroll run already exists for period "
                    + req.periodYear() + "-" + req.periodMonth());
        }

        String runNumber = numberGenerator.nextPayrollRun(companyId);
        PayrollRun run = new PayrollRun(companyId, req.branchId(), runNumber,
                req.periodYear(), req.periodMonth(), req.payDate(), p.userId());
        runs.save(run);
        audit.record(AuditEvent.of(AuditActions.HR_PAYROLL_RUN_CREATE, "payroll_runs", run.getId(), null));
        return toDto(run);
    }

    @Override
    @Transactional(readOnly = true)
    public PayrollRunDto getByUid(String uid) {
        PayrollRun run = requireByUid(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), run.getCompanyId());
        return toDto(run);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PayrollRunDto> listByCompany(Long companyId, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return runs.findByCompanyId(companyId, pageable).map(this::toDto);
    }

    @Override
    public PayrollRunDto calculate(String uid) {
        RequestContext.Principal p = RequestContext.get();
        PayrollRun run = requireByUid(uid);
        scopeGuard.assertCanActIn(p, run.getCompanyId());
        // Allow recalculate from DRAFT or CALCULATED or APPROVED (ADR-0032 D-2, D-6)
        if (run.getStatus() != PayrollRunStatus.DRAFT
                && run.getStatus() != PayrollRunStatus.CALCULATED
                && run.getStatus() != PayrollRunStatus.APPROVED) {
            throw new ConflictException(
                    "Payroll run can only be (re)calculated in DRAFT/CALCULATED/APPROVED status; current: "
                    + run.getStatus());
        }

        Long companyId = run.getCompanyId();
        LocalDate payDate = run.getPayDate();

        // Period bounds for leave overlap query (1st to last day of payroll month)
        YearMonth ym = YearMonth.of(run.getPeriodYear(), run.getPeriodMonth());
        LocalDate periodStart = ym.atDay(1);
        LocalDate periodEnd   = ym.atEndOfMonth();

        // Delete any previously calculated lines (idempotent recalculate).
        // Use deleteAllInBatch so the SQL DELETEs are sent to Postgres immediately — without a
        // flush the write-behind cache would batch the new INSERTs before the DELETEs, violating
        // the unique constraint uq_payroll_line_run_employee (HR-PAY-033).
        List<PayrollLine> existing = lines.findByPayrollRunIdOrderByEmployeeIdAsc(run.getId());
        if (!existing.isEmpty()) {
            lineItems.deleteAllInBatch(
                    existing.stream()
                            .flatMap(l -> lineItems.findByPayrollLineIdOrderByItemKindAscLabelAsc(l.getId()).stream())
                            .toList());
            // In batch too: a plain delete() is write-behind, so it reached Postgres after the line
            // DELETE and broke fk_payroll_statutory_snapshot_line on every recalculation.
            snapshots.deleteAllInBatch(
                    existing.stream()
                            .flatMap(l -> snapshots.findByPayrollLineId(l.getId()).stream())
                            .toList());
            lines.deleteAllInBatch(existing);
        }

        // Who is on this payroll (G-39): active staff with an active contract, plus leavers whose
        // last day falls in (or after) this period — a leaver is paid for their last month and
        // left out of every later one. Anyone employed on no day of the month is skipped.
        List<PayrollMember> members = payrollMembers(companyId, periodStart, periodEnd);
        int headcount = members.size();
        int daysInMonth = ym.lengthOfMonth();

        BigDecimal grossRunTotal  = BigDecimal.ZERO;
        BigDecimal deductRunTotal = BigDecimal.ZERO;
        BigDecimal netRunTotal    = BigDecimal.ZERO;
        BigDecimal erCostTotal    = BigDecimal.ZERO;

        for (PayrollMember member : members) {
            Employee emp = member.employee();
            EmploymentContract contract = member.contract();
            BigDecimal basicSalary = contract.getBaseSalaryAmount();
            String currency = CurrencyCode.value(contract.getCurrency());

            // --- Fix #9: snapshot department name ---
            String departmentName = null;
            if (emp.getDepartmentId() != null) {
                departmentName = departments.findById(emp.getDepartmentId())
                        .map(Department::getName).orElse(null);
            }

            PayrollLine line = new PayrollLine(run.getId(), companyId, emp.getId(),
                    emp.getEmployeeNumber(), emp.getFullName(),
                    departmentName, currency, p.userId());
            lines.save(line);

            // --- EARNINGS: base salary ---
            BigDecimal grossAmount    = basicSalary;
            BigDecimal taxableAmount  = basicSalary;
            BigDecimal pensionable    = basicSalary;
            // G-39: the parts of pay that follow the days employed (basic + pro-ratable earnings),
            // and the one-off final-pay lines that never do.
            BigDecimal proRatableGross       = basicSalary;
            BigDecimal proRatableTaxable     = basicSalary;
            BigDecimal proRatablePensionable = basicSalary;
            BigDecimal finalPayGross         = BigDecimal.ZERO;
            BigDecimal finalPayTaxable       = BigDecimal.ZERO;
            BigDecimal finalPayPensionable   = BigDecimal.ZERO;

            lineItems.save(new PayrollLineItem(line.getId(), companyId, null,
                    "EARNING", "Basic Salary", basicSalary, null, p.userId()));

            // --- EARNINGS & DEDUCTIONS: recurring items (allowances / deductions) ---
            // Fix #6: use pc.getBasis() to detect percentage items
            // Fix #2: handle DEDUCTION-kind components properly
            BigDecimal voluntaryDeductTotal = BigDecimal.ZERO;
            List<EmployeeRecurringItem> recurring = recurringItems.findActiveForEmployee(companyId, emp.getId(), payDate);
            for (EmployeeRecurringItem ri : recurring) {
                var pcOpt = payComponents.findById(ri.getPayComponentId());
                if (pcOpt.isEmpty()) continue;
                PayComponent pc = pcOpt.get();
                BigDecimal itemAmount = ri.getAmountOrPercent();
                // Fix #6: use basis field, not scale/value heuristic
                if (pc.getBasis() == PayComponentBasis.PERCENT_OF_BASIC) {
                    itemAmount = basicSalary.multiply(itemAmount)
                            .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
                }
                if (pc.getKind() == PayComponentKind.EARNING) {
                    grossAmount   = grossAmount.add(itemAmount);
                    if (pc.isTaxable())     taxableAmount = taxableAmount.add(itemAmount);
                    if (pc.isPensionable()) pensionable   = pensionable.add(itemAmount);
                    if (FinalPayNotes.isFinalPay(ri)) {
                        finalPayGross = finalPayGross.add(itemAmount);
                        if (pc.isTaxable()) finalPayTaxable = finalPayTaxable.add(itemAmount);
                        if (pc.isPensionable()) finalPayPensionable = finalPayPensionable.add(itemAmount);
                    } else if (pc.isProRatable()) {
                        proRatableGross = proRatableGross.add(itemAmount);
                        if (pc.isTaxable())     proRatableTaxable     = proRatableTaxable.add(itemAmount);
                        if (pc.isPensionable()) proRatablePensionable = proRatablePensionable.add(itemAmount);
                    }
                    lineItems.save(new PayrollLineItem(line.getId(), companyId, pc.getId(),
                            "EARNING", pc.getName(), itemAmount, pc.getGlAccountId(), p.userId()));
                } else {
                    // Fix #2: DEDUCTION kind — reduce net, record as DEDUCTION line item
                    voluntaryDeductTotal = voluntaryDeductTotal.add(itemAmount);
                    if (pc.getGlAccountId() == null && itemAmount.signum() > 0) {
                        // G-13d: no GL account → the journal would silently drop this deduction.
                        flagLine(line, "Deduction \"" + pc.getName() + "\" has no GL account."
                                + " Set one on the pay component, then recalculate.");
                    }
                    lineItems.save(new PayrollLineItem(line.getId(), companyId, pc.getId(),
                            "DEDUCTION", pc.getName(), itemAmount, pc.getGlAccountId(), p.userId()));
                }
            }

            // --- Joiners and leavers: pro-rate by calendar days employed (G-39) ---
            // Owner ruling 2026-12-23: calendar days employed in the month ÷ calendar days in the
            // month, on basic pay and the pro-ratable earnings. Shown on the payslip as a negative
            // earning, like unpaid leave, so earnings still add up to gross pay.
            BigDecimal basicPaid = basicSalary;
            BigDecimal pensionableFullMonth = pensionable;
            BigDecimal employmentCut = BigDecimal.ZERO;
            BigDecimal employmentTaxableCut = BigDecimal.ZERO;
            int daysEmployed = member.daysEmployed();
            if (daysEmployed < daysInMonth) {
                employmentCut = proRatableGross.subtract(byDays(proRatableGross, daysEmployed, daysInMonth));
                employmentTaxableCut = proRatableTaxable.subtract(
                        byDays(proRatableTaxable, daysEmployed, daysInMonth));
                pensionable = pensionable.subtract(proRatablePensionable.subtract(
                        byDays(proRatablePensionable, daysEmployed, daysInMonth)));
                basicPaid = byDays(basicSalary, daysEmployed, daysInMonth);
                if (employmentCut.signum() > 0) {
                    lineItems.save(new PayrollLineItem(line.getId(), companyId, null,
                            "EARNING", "Pro-rated: " + daysEmployed + " of " + daysInMonth + " days",
                            employmentCut.negate(), null, p.userId()));
                }
            }

            // --- Unpaid leave pro-rata (FR-HR-13) ---
            // The reduction is applied to the PAY itself (G-02), so gross pay, PAYE, SDL, WCF, the
            // payslip and the GL wages posting all use one reduced figure. Fixed 22-day month.
            // Valued on the full month's pay (a day of unpaid leave costs the same for a joiner),
            // and never on a leaver's one-off final-pay lines.
            BigDecimal unpaidDeduction = BigDecimal.ZERO;
            BigDecimal unpaidTaxableCut = BigDecimal.ZERO;
            BigDecimal unpaidPensionableCut = BigDecimal.ZERO;
            BigDecimal unpaidLeaveDays = leaveRequests.sumApprovedUnpaidDaysOverlapping(
                    companyId, emp.getId(), periodStart, periodEnd);
            if (unpaidLeaveDays == null) unpaidLeaveDays = BigDecimal.ZERO;
            if (unpaidLeaveDays.signum() > 0) {
                BigDecimal leaveBase = grossAmount.subtract(finalPayGross);
                BigDecimal paidGross = StatutoryCalculator
                        .proRate(leaveBase, unpaidLeaveDays, DEFAULT_PERIOD_WORKING_DAYS)
                        .setScale(0, RoundingMode.HALF_UP);
                unpaidDeduction = leaveBase.subtract(paidGross);
                if (unpaidDeduction.signum() > 0) {
                    // Shown on the payslip as a negative earning so earnings still add up to gross pay.
                    lineItems.save(new PayrollLineItem(line.getId(), companyId, null,
                            "EARNING", "Unpaid leave (" + unpaidLeaveDays.stripTrailingZeros().toPlainString()
                                    + " of " + DEFAULT_PERIOD_WORKING_DAYS + " days)",
                            unpaidDeduction.negate(), null, p.userId()));
                }
                BigDecimal taxableBase = taxableAmount.subtract(finalPayTaxable);
                unpaidTaxableCut = taxableBase.subtract(StatutoryCalculator
                        .proRate(taxableBase, unpaidLeaveDays, DEFAULT_PERIOD_WORKING_DAYS)
                        .setScale(0, RoundingMode.HALF_UP));
                // Owner ruling 2026-12-24: NSSF follows the wages actually earned, so unpaid leave
                // reduces the pensionable base too (valued on the full month, like gross).
                BigDecimal pensionableBase = pensionableFullMonth.subtract(finalPayPensionable);
                unpaidPensionableCut = pensionableBase.subtract(StatutoryCalculator
                        .proRate(pensionableBase, unpaidLeaveDays, DEFAULT_PERIOD_WORKING_DAYS)
                        .setScale(0, RoundingMode.HALF_UP));
            }
            grossAmount   = grossAmount.subtract(employmentCut).subtract(unpaidDeduction).max(BigDecimal.ZERO);
            taxableAmount = taxableAmount.subtract(employmentTaxableCut).subtract(unpaidTaxableCut)
                    .max(BigDecimal.ZERO);
            pensionable   = pensionable.subtract(unpaidPensionableCut).max(BigDecimal.ZERO);

            // --- STATUTORY DEDUCTIONS ---
            // PAYE base = taxable pay − employee NSSF (G-01); see StatutoryCalculator#computeForPeriod.
            StatutoryCalculator.StatutoryResult stat = calculator.computeForPeriod(
                    companyId, payDate, grossAmount, taxableAmount, basicPaid, pensionable,
                    headcount, contract.isNssfMember());

            BigDecimal payeAmt    = contract.isPayeResident()  ? stat.paye()         : BigDecimal.ZERO;
            BigDecimal nssfEmpAmt = contract.isNssfMember()    ? stat.nssfEmployee() : BigDecimal.ZERO;
            BigDecimal nssfErAmt  = contract.isNssfMember()    ? stat.nssfEmployer() : BigDecimal.ZERO;
            BigDecimal wcfAmt     = contract.isWcfCovered()    ? stat.wcfEmployer()  : BigDecimal.ZERO;
            BigDecimal sdlAmt     = contract.isSdlCounted()    ? stat.sdlEmployer()  : BigDecimal.ZERO;
            BigDecimal heslbAmt   = contract.isHeslbBorrower() ? stat.heslb()        : BigDecimal.ZERO;

            // --- LOAN DEDUCTIONS ---
            // G-39: in a leaver's final month the whole outstanding balance is offset, up to the
            // net pay left after the other deductions; what still remains is noted on the line
            // (not flagged — it cannot be recovered through payroll, so it must not block the run).
            List<EmployeeLoan> activeLoans = loans.findActiveWithBalance(companyId, emp.getId());
            BigDecimal loanDeductTotal = BigDecimal.ZERO;
            BigDecimal netRoom = grossAmount.subtract(payeAmt).subtract(nssfEmpAmt).subtract(heslbAmt)
                    .subtract(voluntaryDeductTotal).max(BigDecimal.ZERO);
            for (EmployeeLoan loan : activeLoans) {
                BigDecimal installment;
                if (member.finalMonth()) {
                    installment = loan.getOutstandingAmount().min(netRoom);
                    netRoom = netRoom.subtract(installment);
                    BigDecimal stillOwed = loan.getOutstandingAmount().subtract(installment);
                    if (stillOwed.signum() > 0) {
                        noteLine(line, "Leaver: loan " + loan.getLoanNumber() + " still has "
                                + stillOwed.setScale(0, RoundingMode.HALF_UP).toPlainString()
                                + " owing after the final pay. Recover it outside payroll.");
                    }
                    if (installment.signum() <= 0) continue;
                } else {
                    installment = loan.getInstallmentAmount().min(loan.getOutstandingAmount());
                }
                loanDeductTotal = loanDeductTotal.add(installment);
                lineItems.save(new PayrollLineItem(line.getId(), companyId, null,
                        "DEDUCTION", LOAN_ITEM_PREFIX + loan.getLoanNumber(),
                        installment, loan.getGlAccountId(), p.userId()));
            }

            // --- COMPUTE NET ---
            BigDecimal totalDeductions = payeAmt.add(nssfEmpAmt).add(heslbAmt)
                    .add(loanDeductTotal).add(voluntaryDeductTotal);
            BigDecimal netAmount = grossAmount.subtract(totalDeductions);
            // Fix #7: preserve negative net amount — do NOT force to zero (ADR-0032 D-6 chk_payroll_line_net_nonneg)
            if (netAmount.compareTo(BigDecimal.ZERO) < 0) {
                flagLine(line, "Net amount negative after deductions: " + netAmount.toPlainString());
                // netAmount stays negative — DB allows it on FLAGGED lines
            }

            // Write summary to line
            line.setGrossAmount(grossAmount);
            line.setTaxableAmount(taxableAmount);
            line.setNetAmount(netAmount);
            line.setPayeAmount(payeAmt);
            line.setNssfEmployeeAmount(nssfEmpAmt);
            line.setHeslbAmount(heslbAmt);
            line.setVoluntaryDeductionTotal(voluntaryDeductTotal);
            line.setLoanDeductionTotal(loanDeductTotal);
            line.setNssfEmployerAmount(nssfErAmt);
            line.setWcfEmployerAmount(wcfAmt);
            line.setSdlEmployerAmount(sdlAmt);
            line.setUpdatedAt(Instant.now());
            line.setUpdatedBy(p.userId());

            // --- Payee snapshot (ADR-0040 D-11) ---
            // Snapshot the employee's payee target onto the line at calculate time.
            // If the method is set but the required target is missing/blank, FLAG the line.
            snapshotPayee(emp, line);

            // Statutory snapshot for reproducibility (NFR-HR-02)
            PayrollStatutorySnapshot snap = new PayrollStatutorySnapshot(
                    line.getId(), companyId, payDate, p.userId());
            snap.setAppliedPayeBandSetUid(stat.payeBandSetUid());
            snap.setAppliedNssfSetUid(stat.nssfSetUid());
            snap.setAppliedWcfSetUid(stat.wcfSetUid());
            snap.setAppliedSdlSetUid(stat.sdlSetUid());
            snap.setAppliedHeslbSetUid(stat.heslbSetUid());
            snapshots.save(snap);

            // Accumulate run totals
            BigDecimal employerCost = nssfErAmt.add(wcfAmt).add(sdlAmt);
            grossRunTotal  = grossRunTotal.add(grossAmount);
            deductRunTotal = deductRunTotal.add(totalDeductions);
            netRunTotal    = netRunTotal.add(netAmount);
            erCostTotal    = erCostTotal.add(employerCost);
        }

        run.setGrossTotal(grossRunTotal);
        run.setDeductionTotal(deductRunTotal);
        run.setNetTotal(netRunTotal);
        run.setEmployerCostTotal(erCostTotal);
        run.setStatus(PayrollRunStatus.CALCULATED);
        run.setCalculatedAt(Instant.now());
        run.setUpdatedAt(Instant.now());
        run.setUpdatedBy(p.userId());

        audit.record(AuditEvent.of(AuditActions.HR_PAYROLL_RUN_CALCULATE, "payroll_runs", run.getId(), null));
        return toDto(run);
    }

    @Override
    public PayrollRunDto approve(String uid) {
        RequestContext.Principal p = RequestContext.get();
        PayrollRun run = requireByUid(uid);
        scopeGuard.assertCanActIn(p, run.getCompanyId());
        requireStatus(run, PayrollRunStatus.CALCULATED);

        // Fix #5: Guard — no FLAGGED lines allowed (ADR-0032 D-2/D-6, BR-HR-07)
        List<PayrollLine> flaggedLines = lines.findByPayrollRunIdAndStatus(run.getId(), PayrollLineStatus.FLAGGED);
        if (!flaggedLines.isEmpty()) {
            String reasons = flaggedLines.stream()
                    .map(l -> l.getEmployeeNumber() + ": " + l.getFlagReason())
                    .collect(Collectors.joining("; "));
            throw new ConflictException("Cannot approve run with FLAGGED payroll lines. Resolve: " + reasons);
        }

        // G-31 maker-checker: the person who prepared the run — created it, calculated it, or
        // confirmed a leaver's final-pay lines in it — cannot also approve it.
        MakerChecker.requireSomeoneElse(p, preparedBy(run, p),
                "Someone else must approve this run. You prepared it, so a second person has to"
                        + " check it before it is approved.",
                audit, "payroll_runs", run.getId(), run.getUid(), "PAYROLL_APPROVE_OWN_RUN");

        run.setStatus(PayrollRunStatus.APPROVED);
        run.setApprovedAt(Instant.now());
        run.setApprovedBy(p.userId());
        run.setUpdatedAt(Instant.now());
        run.setUpdatedBy(p.userId());
        audit.record(AuditEvent.of(AuditActions.HR_PAYROLL_RUN_APPROVE, "payroll_runs", run.getId(), null));
        return toDto(run);
    }

    @Override
    public PayrollRunDto post(String uid) {
        RequestContext.Principal p = RequestContext.get();
        PayrollRun run = requireByUid(uid);
        scopeGuard.assertCanActIn(p, run.getCompanyId());
        requireStatus(run, PayrollRunStatus.APPROVED);

        // G-13: refuse up front what the GL handler would otherwise fail on after the run already
        // looks POSTED (unmapped posting accounts, deductions with no GL account).
        assertPostable(run);

        // G-03: deductions are final from here — take the loan instalments off the balances.
        applyLoanRepayments(run, p.userId());

        // Publish outbox event; PayrollPostingHandler will post the GL journal and update glEntryUid
        outbox.publish(DomainEventType.PAYROLL_FINALISED, DomainEventType.AGG_PAYROLL_RUN,
                run.getId(), run.getUid(), run.getCompanyId(), run.getBranchId(),
                new PayrollFinalisedPayload(run.getUid(), run.getCompanyId(), run.getBranchId(),
                        run.getPayDate(), run.getRunNumber()));

        run.setStatus(PayrollRunStatus.POSTED);
        run.setPostedAt(Instant.now());
        run.setPostedBy(p.userId());
        run.setUpdatedAt(Instant.now());
        run.setUpdatedBy(p.userId());

        // Generate payslips
        generatePayslips(run, p.userId());

        audit.record(AuditEvent.of(AuditActions.HR_PAYROLL_RUN_POST, "payroll_runs", run.getId(), null));
        return toDto(run);
    }

    @Override
    public PayrollRunDto disburse(String uid, DisburseRequest req) {
        RequestContext.Principal p = RequestContext.get();
        PayrollRun run = requireByUid(uid);
        scopeGuard.assertCanActIn(p, run.getCompanyId());
        if (run.getStatus() != PayrollRunStatus.POSTED) {
            throw new ConflictException("Payroll run must be in POSTED status to disburse.");
        }
        if (run.getNetTotal().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ConflictException("Payroll run net total must be > 0 to disburse.");
        }

        // ADR-0084 B-3. Not updated_by: by now that is whoever posted the run, and two people must be
        // able to run a payroll between them.
        MakerChecker.requireSomeoneElse(p, enteredBy(run, p),
                "Someone else must pay out this run. You prepared it, so a second person has to"
                        + " release the money.",
                audit, "payroll_runs", run.getId(), run.getUid(), "PAYROLL_DISBURSE_OWN_RUN");

        // Fix #4: post cash disbursement — DR NET_WAGES_PAYABLE / CR bank GL (ADR-0032 D-9, FR-HR-20)
        String companyUid = companies.findById(run.getCompanyId())
                .orElseThrow(() -> NotFoundException.of("Company", run.getCompanyId().toString()))
                .getUid();
        String netWagesPayableUid = glConfigResolver
                .resolve(run.getCompanyId(), GlConfigKey.NET_WAGES_PAYABLE)
                .getUid();
        LocalDate txnDate = req.txnDate() != null ? req.txnDate() : run.getPayDate();
        // System settlement, not a user's direct entry: the counter account is payroll's own
        // NET_WAGES_PAYABLE control account, which the user-facing direct-entry guards refuse by
        // design (it is PAYROLL_CLEARING, allowManualPosting=false). Booked to the run's branch so
        // it clears the liability the run itself credited there.
        cashDirectEntryService.recordSystemEntry(new RecordDirectEntryRequest(
                companyUid,
                req.cashBankAccountUid(),
                CashTxnDirection.OUT,
                run.getNetTotal(),
                txnDate,
                netWagesPayableUid,
                "Net wages disbursement for " + run.getRunNumber()
        ), run.getBranchId());

        run.setStatus(PayrollRunStatus.PAID);
        run.setPaidAt(Instant.now());
        run.setUpdatedAt(Instant.now());
        run.setUpdatedBy(p.userId());
        audit.record(AuditEvent.of(AuditActions.HR_PAYROLL_RUN_DISBURSE, "payroll_runs", run.getId(), null));
        return toDto(run);
    }

    @Override
    public PayrollRunDto reverse(String uid) {
        RequestContext.Principal p = RequestContext.get();
        PayrollRun run = requireByUid(uid);
        scopeGuard.assertCanActIn(p, run.getCompanyId());
        if (run.getStatus() != PayrollRunStatus.POSTED && run.getStatus() != PayrollRunStatus.PAID) {
            throw new ConflictException("Only POSTED or PAID payroll runs can be reversed.");
        }
        if (run.getStatus() == PayrollRunStatus.PAID) {
            // G-13c: the net wages have already left the bank/cash account and there is no
            // disbursement reversal. Reversing only the journal would leave the payment standing.
            throw new ConflictException("This payroll run has already been paid out, so it cannot be"
                    + " reversed here. Reverse the wage payment in Cash and Bank first, then ask your"
                    + " accountant to correct the payroll with a manual journal.");
        }

        // G-31 maker-checker: reversing a posted run needs someone other than the person who posted it.
        MakerChecker.requireSomeoneElse(p, MakerChecker.isMe(p, run.getPostedBy()),
                "Someone else must reverse this run. You posted it, so a second person has to"
                        + " confirm the reversal.",
                audit, "payroll_runs", run.getId(), run.getUid(), "PAYROLL_REVERSE_OWN_POST");

        // G-03: put the loan instalments this run took back on the balances.
        restoreLoanRepayments(run, p.userId());

        outbox.publish(DomainEventType.PAYROLL_REVERSED, DomainEventType.AGG_PAYROLL_RUN,
                run.getId(), run.getUid(), run.getCompanyId(), run.getBranchId(),
                new PayrollReversedPayload(run.getUid(), run.getCompanyId(), run.getBranchId(),
                        run.getPayDate(), run.getRunNumber(), run.getGlEntryUid()));

        run.setStatus(PayrollRunStatus.REVERSED);
        run.setReversedAt(Instant.now());
        run.setUpdatedAt(Instant.now());
        run.setUpdatedBy(p.userId());
        audit.record(AuditEvent.of(AuditActions.HR_PAYROLL_RUN_REVERSE, "payroll_runs", run.getId(), null));
        return toDto(run);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PayrollLineDto> listLines(String uid) {
        PayrollRun run = requireByUid(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), run.getCompanyId());
        return lines.findByPayrollRunIdOrderByEmployeeIdAsc(run.getId()).stream().map(this::toLineDto).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public String exportEftBatch(String runUid) {
        PayrollRun run = requireByUid(runUid);
        scopeGuard.assertCanActIn(RequestContext.get(), run.getCompanyId());
        assertDisbursable(run);

        List<PayrollLine> runLines = lines.findByPayrollRunIdOrderByEmployeeIdAsc(run.getId());

        String header = "employee_number,employee_name,payee_method,payee_bank_name,"
                + "payee_account_name,payee_account_ref,net_amount,currency";

        String rows = runLines.stream()
                .map(l -> Stream.of(
                        csvEscape(l.getEmployeeNumber()),
                        csvEscape(l.getEmployeeName()),
                        csvEscape(l.getPayeeMethod()),
                        csvEscape(l.getPayeeBankName()),
                        csvEscape(l.getPayeeAccountName()),
                        csvEscape(l.getPayeeAccountRef()),
                        l.getNetAmount().toPlainString(),
                        csvEscape(CurrencyCode.value(l.getCurrency()))
                ).collect(Collectors.joining(",")))
                .collect(Collectors.joining("\n"));

        return rows.isEmpty() ? header : header + "\n" + rows;
    }

    // --- private helpers ---

    /**
     * The bank file is an instruction to pay each employee's net — so it may only be produced for a
     * run whose amounts are approved and on the books: POSTED (about to be disbursed, which itself
     * requires POSTED) or PAID (re-download after disbursement). A DRAFT / CALCULATED / APPROVED run
     * can still change and has not been posted; a REVERSED run must not be paid at all. Enforced
     * here, not only on the screen, so a direct call to the endpoint cannot produce one either.
     */
    private static void assertDisbursable(PayrollRun run) {
        PayrollRunStatus status = run.getStatus();
        if (status == PayrollRunStatus.POSTED || status == PayrollRunStatus.PAID) {
            return;
        }
        if (status == PayrollRunStatus.REVERSED) {
            throw new ConflictException(
                    "This payroll run has been reversed, so a bank payment file cannot be produced for it.");
        }
        throw new ConflictException(
                "A bank payment file can only be produced once the payroll run has been approved and"
                + " posted. Post this run first, then download the bank file.");
    }

    /**
     * Snapshots the employee's payee details onto the payroll line.
     * If the payment_method is set but its required account target is blank, flags the line.
     */
    private void snapshotPayee(Employee emp, PayrollLine line) {
        PaymentMethod method = emp.getPaymentMethod();
        if (method == null) {
            // No payment method configured — leave snapshot fields null, line stays OK.
            return;
        }

        line.setPayeeMethod(method.name());
        line.setPayeeBankName(emp.getBankName());
        line.setPayeeAccountName(emp.getBankAccountName());

        switch (method) {
            case BANK_TRANSFER -> {
                String acct = emp.getBankAccountNo();
                if (acct == null || acct.isBlank()) {
                    flagLine(line, "Payment method is BANK_TRANSFER but bank_account_no is missing on employee "
                            + emp.getEmployeeNumber());
                } else {
                    line.setPayeeAccountRef(acct);
                }
            }
            case MOBILE_MONEY -> {
                String mno = emp.getMobileMoneyNo();
                if (mno == null || mno.isBlank()) {
                    flagLine(line, "Payment method is MOBILE_MONEY but mobile_money_no is missing on employee "
                            + emp.getEmployeeNumber());
                } else {
                    line.setPayeeAccountRef(mno);
                }
            }
            case CASH, CHEQUE -> {
                // No account reference required for CASH/CHEQUE.
            }
        }
    }

    private static String csvEscape(String value) {
        if (value == null) return "";
        // Wrap in quotes if the value contains a comma, quote, or newline.
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private void generatePayslips(PayrollRun run, Long userId) {
        List<PayrollLine> runLines = lines.findByPayrollRunIdOrderByEmployeeIdAsc(run.getId());
        for (PayrollLine line : runLines) {
            if (payslips.findByPayrollRunIdAndEmployeeId(run.getId(), line.getEmployeeId()).isPresent()) continue;
            BigDecimal totalDeduct = line.getPayeAmount()
                    .add(line.getNssfEmployeeAmount())
                    .add(line.getHeslbAmount())
                    .add(line.getLoanDeductionTotal())
                    .add(line.getVoluntaryDeductionTotal());
            BigDecimal employerCost = line.getNssfEmployerAmount()
                    .add(line.getWcfEmployerAmount())
                    .add(line.getSdlEmployerAmount());
            // Fix #8: use global sequence for unique PAYSLIP-##### numbers (ADR-0032 D-14)
            String slipNumber = numberGenerator.nextPayslip(run.getCompanyId());
            payslips.save(new Payslip(run.getCompanyId(), run.getId(), line.getId(), line.getEmployeeId(),
                    slipNumber, run.getPayDate(),
                    line.getGrossAmount(), totalDeduct, line.getNetAmount(), employerCost,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, userId));
        }
    }

    private static final String LOAN_ITEM_PREFIX = "Loan Repayment: ";

    /**
     * G-13a/d. Posting is asynchronous (outbox), so a gap found by the GL handler would leave a
     * POSTED run with no journal. Refuse here instead, with a message the payroll officer can act on.
     */
    private void assertPostable(PayrollRun run) {
        List<PayrollLine> runLines = lines.findByPayrollRunIdOrderByEmployeeIdAsc(run.getId());
        BigDecimal gross = BigDecimal.ZERO, paye = BigDecimal.ZERO, nssf = BigDecimal.ZERO,
                wcf = BigDecimal.ZERO, sdl = BigDecimal.ZERO, heslb = BigDecimal.ZERO,
                net = BigDecimal.ZERO, employer = BigDecimal.ZERO;
        for (PayrollLine line : runLines) {
            gross    = gross.add(line.getGrossAmount());
            paye     = paye.add(line.getPayeAmount());
            nssf     = nssf.add(line.getNssfEmployeeAmount()).add(line.getNssfEmployerAmount());
            wcf      = wcf.add(line.getWcfEmployerAmount());
            sdl      = sdl.add(line.getSdlEmployerAmount());
            heslb    = heslb.add(line.getHeslbAmount());
            net      = net.add(line.getNetAmount());
            employer = employer.add(line.getNssfEmployerAmount()).add(line.getWcfEmployerAmount())
                    .add(line.getSdlEmployerAmount());
            for (PayrollLineItem item : lineItems.findByPayrollLineIdOrderByItemKindAscLabelAsc(line.getId())) {
                if ("DEDUCTION".equals(item.getItemKind()) && item.getGlAccountId() == null
                        && item.getAmount() != null && item.getAmount().signum() > 0) {
                    throw new ConflictException("The deduction \"" + item.getLabel() + "\" for "
                            + line.getEmployeeName() + " has no GL account, so it cannot be posted."
                            + " Set a GL account on the pay component, recalculate the run and"
                            + " approve it again.");
                }
            }
        }
        Long companyId = run.getCompanyId();
        if (gross.signum() > 0)    glConfigResolver.resolve(companyId, GlConfigKey.SALARY_EXPENSE);
        if (employer.signum() > 0) glConfigResolver.resolve(companyId, GlConfigKey.EMPLOYER_STATUTORY_EXPENSE);
        if (paye.signum() > 0)     glConfigResolver.resolve(companyId, GlConfigKey.PAYE_PAYABLE);
        if (nssf.signum() > 0)     glConfigResolver.resolve(companyId, GlConfigKey.NSSF_PAYABLE);
        if (wcf.signum() > 0)      glConfigResolver.resolve(companyId, GlConfigKey.WCF_PAYABLE);
        if (sdl.signum() > 0)      glConfigResolver.resolve(companyId, GlConfigKey.SDL_PAYABLE);
        if (heslb.signum() > 0)    glConfigResolver.resolve(companyId, GlConfigKey.HESLB_PAYABLE);
        if (net.signum() > 0)      glConfigResolver.resolve(companyId, GlConfigKey.NET_WAGES_PAYABLE);
    }

    /**
     * G-03. Reduces each loan's outstanding by what the run deducted and records a DEDUCTED
     * instalment against the run. Idempotent: a loan that already has a DEDUCTED instalment for this
     * run is skipped, so a retry never reduces twice. A loan reaching zero becomes SETTLED.
     */
    private void applyLoanRepayments(PayrollRun run, Long userId) {
        Long companyId = run.getCompanyId();
        String duePeriod = String.format("%04d-%02d", run.getPeriodYear(), run.getPeriodMonth());
        Instant now = Instant.now();
        var done = loanInstallments.findByCompanyIdAndDeductedInRunUidAndStatus(
                companyId, run.getUid(), LoanInstallmentStatus.DEDUCTED);
        for (PayrollLine line : lines.findByPayrollRunIdOrderByEmployeeIdAsc(run.getId())) {
            for (PayrollLineItem item : lineItems.findByPayrollLineIdOrderByItemKindAscLabelAsc(line.getId())) {
                if (!"DEDUCTION".equals(item.getItemKind()) || item.getLabel() == null
                        || !item.getLabel().startsWith(LOAN_ITEM_PREFIX)
                        || item.getAmount() == null || item.getAmount().signum() <= 0) {
                    continue;
                }
                EmployeeLoan loan = loans.findByCompanyIdAndLoanNumber(companyId,
                        item.getLabel().substring(LOAN_ITEM_PREFIX.length())).orElse(null);
                if (loan == null || done.stream().anyMatch(i -> i.getEmployeeLoanId().equals(loan.getId()))) {
                    continue;
                }
                BigDecimal amount = item.getAmount().min(loan.getOutstandingAmount());
                if (amount.signum() <= 0) {
                    continue;
                }
                Short last = loanInstallments.maxInstallmentNo(companyId, loan.getId());
                EmployeeLoanInstallment inst = new EmployeeLoanInstallment(companyId, loan.getId(),
                        (short) ((last == null ? 0 : last) + 1), loan.getInstallmentAmount(), duePeriod, userId);
                inst.setDeductedInRunUid(run.getUid());
                inst.setDeductedAmount(amount);
                inst.setDueDate(run.getPayDate());
                inst.setPaidAt(now);
                inst.setStatus(LoanInstallmentStatus.DEDUCTED);
                loanInstallments.save(inst);

                loan.setOutstandingAmount(loan.getOutstandingAmount().subtract(amount));
                if (loan.getOutstandingAmount().signum() == 0) {
                    loan.setStatus(LoanStatus.SETTLED);
                }
                loan.setUpdatedAt(now);
                loan.setUpdatedBy(userId);
                loans.save(loan);
            }
        }
    }

    /** Undoes {@link #applyLoanRepayments}: balances restored, instalments CANCELLED (kept for audit). */
    private void restoreLoanRepayments(PayrollRun run, Long userId) {
        Instant now = Instant.now();
        for (EmployeeLoanInstallment inst : loanInstallments.findByCompanyIdAndDeductedInRunUidAndStatus(
                run.getCompanyId(), run.getUid(), LoanInstallmentStatus.DEDUCTED)) {
            EmployeeLoan loan = loans.findByCompanyIdAndId(run.getCompanyId(), inst.getEmployeeLoanId())
                    .orElse(null);
            if (loan != null && inst.getDeductedAmount() != null) {
                loan.setOutstandingAmount(loan.getOutstandingAmount().add(inst.getDeductedAmount()));
                if (loan.getStatus() == LoanStatus.SETTLED) {
                    loan.setStatus(LoanStatus.ACTIVE);
                }
                loan.setUpdatedAt(now);
                loan.setUpdatedBy(userId);
                loans.save(loan);
            }
            inst.setStatus(LoanInstallmentStatus.CANCELLED);
            inst.setUpdatedAt(now);
            inst.setUpdatedBy(userId);
            loanInstallments.save(inst);
        }
    }

    /**
     * G-31. Did the caller prepare this run? The creator ({@code created_by}); the calculator
     * ({@code updated_by} — only calculate moves a run to CALCULATED and nothing else touches it
     * there — and each line's {@code created_by}); or whoever confirmed final-pay lines for an
     * employee on the run (the recurring item's {@code created_by}).
     */
    private boolean preparedBy(PayrollRun run, RequestContext.Principal p) {
        return MakerChecker.isMe(p, run.getUpdatedBy()) || enteredBy(run, p);
    }

    /** Created or calculated the run, or confirmed final pay in it, whatever happened to it since. */
    private boolean enteredBy(PayrollRun run, RequestContext.Principal p) {
        if (MakerChecker.isMe(p, run.getCreatedBy())) {
            return true;
        }
        for (PayrollLine line : lines.findByPayrollRunIdOrderByEmployeeIdAsc(run.getId())) {
            if (MakerChecker.isMe(p, line.getCreatedBy())) {
                return true;
            }
            for (EmployeeRecurringItem item : recurringItems.findByCompanyIdAndEmployeeId(
                    run.getCompanyId(), line.getEmployeeId())) {
                if (FinalPayNotes.isFinalPay(item) && MakerChecker.isMe(p, item.getCreatedBy())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A payroll line to calculate: who, under which contract, and how much of the month. */
    private record PayrollMember(Employee employee, EmploymentContract contract,
                                 int daysEmployed, boolean finalMonth) {}

    /**
     * G-39. Active employees with an active contract, plus leavers (TERMINATED, last day on or
     * after the period start) under the contract that was in force on their last day. Each is
     * paid for the calendar days from their hire date (or the 1st) to their last day (or the
     * month end); someone employed on no day of the month is left out.
     */
    private List<PayrollMember> payrollMembers(Long companyId, LocalDate periodStart, LocalDate periodEnd) {
        List<PayrollMember> members = new ArrayList<>();
        for (Employee e : employees.findByCompanyIdAndStatus(companyId, EmploymentStatus.ACTIVE)) {
            contracts.findByCompanyIdAndEmployeeIdAndActiveTrue(companyId, e.getId())
                    .ifPresent(c -> addMember(members, e, c, periodStart, periodEnd, null));
        }
        for (Employee e : employees.findByCompanyIdAndStatusAndTerminationDateGreaterThanEqual(
                companyId, EmploymentStatus.TERMINATED, periodStart)) {
            LocalDate lastDay = e.getTerminationDate();
            contracts.findByCompanyIdAndEmployeeId(companyId, e.getId()).stream()
                    .filter(c -> !c.getStartDate().isAfter(lastDay))
                    .max(Comparator.comparing(EmploymentContract::getStartDate))
                    .ifPresent(c -> addMember(members, e, c, periodStart, periodEnd, lastDay));
        }
        return members;
    }

    private static void addMember(List<PayrollMember> members, Employee e, EmploymentContract c,
                                  LocalDate periodStart, LocalDate periodEnd, LocalDate lastDay) {
        LocalDate from = e.getHireDate() != null && e.getHireDate().isAfter(periodStart)
                ? e.getHireDate() : periodStart;
        boolean finalMonth = lastDay != null && !lastDay.isAfter(periodEnd);
        LocalDate to = finalMonth ? lastDay : periodEnd;
        if (to.isBefore(from)) {
            return; // not employed on any day of this month
        }
        members.add(new PayrollMember(e, c, (int) ChronoUnit.DAYS.between(from, to) + 1, finalMonth));
    }

    /** {@code amount × days ÷ daysInMonth}, to whole shillings. */
    private static BigDecimal byDays(BigDecimal amount, int days, int daysInMonth) {
        return amount.multiply(BigDecimal.valueOf(days))
                .divide(BigDecimal.valueOf(daysInMonth), 0, RoundingMode.HALF_UP);
    }

    /** Adds a note to a line without flagging it (the run can still be approved). */
    private static void noteLine(PayrollLine line, String note) {
        line.setFlagReason(appendReason(line.getFlagReason(), note));
    }

    /** Flags a payroll line, keeping any reason already recorded. */
    private static void flagLine(PayrollLine line, String reason) {
        line.setStatus(PayrollLineStatus.FLAGGED);
        line.setFlagReason(appendReason(line.getFlagReason(), reason));
    }

    /** flag_reason is VARCHAR(255): keep what fits rather than fail the whole calculation. */
    private static String appendReason(String existing, String reason) {
        String joined = existing == null || existing.isBlank() ? reason : existing + "; " + reason;
        return joined.length() <= 255 ? joined : joined.substring(0, 254) + "…";
    }

    private void requireStatus(PayrollRun run, PayrollRunStatus expected) {
        if (run.getStatus() != expected) {
            throw new ConflictException("Payroll run must be in " + expected + " status; current: " + run.getStatus());
        }
    }

    private PayrollRun requireByUid(String uid) {
        return runs.findByUid(uid).orElseThrow(() -> NotFoundException.of("PayrollRun", uid));
    }

    private PayrollRunDto toDto(PayrollRun r) {
        return new PayrollRunDto(r.getId(), r.getUid(), r.getCompanyId(), r.getBranchId(),
                r.getRunNumber(), r.getPeriodYear(), r.getPeriodMonth(), r.getPayDate(),
                r.getStatus(), r.getGrossTotal(), r.getDeductionTotal(), r.getNetTotal(),
                r.getEmployerCostTotal(), r.getCalculatedAt(), r.getApprovedAt(),
                r.getPostedAt(), r.getPaidAt(), r.getReversedAt(),
                r.getApprovedBy(), r.getPostedBy(), r.getGlEntryUid(), r.getReversalOfRunUid(),
                approverNameOf(r));
    }

    private String approverNameOf(PayrollRun r) {
        Long approver = r.getApprovedBy();
        return approver == null ? null : userLookup.displayNamesByIds(List.of(approver)).get(approver);
    }

    private PayrollLineDto toLineDto(PayrollLine l) {
        return new PayrollLineDto(l.getId(), l.getUid(), l.getPayrollRunId(), l.getEmployeeId(),
                l.getEmployeeNumber(), l.getEmployeeName(), l.getDepartmentName(),
                l.getGrossAmount(), l.getTaxableAmount(), l.getNetAmount(),
                l.getPayeAmount(), l.getNssfEmployeeAmount(), l.getHeslbAmount(),
                l.getVoluntaryDeductionTotal(), l.getLoanDeductionTotal(),
                l.getNssfEmployerAmount(), l.getWcfEmployerAmount(), l.getSdlEmployerAmount(),
                l.getStatus(), l.getFlagReason(), CurrencyCode.value(l.getCurrency()),
                l.getContractId(),
                l.getPayeeMethod(), l.getPayeeAccountRef(), l.getPayeeBankName(), l.getPayeeAccountName());
    }
}
