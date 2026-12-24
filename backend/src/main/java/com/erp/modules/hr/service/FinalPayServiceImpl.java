package com.erp.modules.hr.service;

import com.erp.modules.hr.domain.dto.ConfirmFinalPayRequest;
import com.erp.modules.hr.domain.dto.FinalPayDto;
import com.erp.modules.hr.domain.dto.FinalPayLineDto;
import com.erp.modules.hr.domain.entity.Employee;
import com.erp.modules.hr.domain.entity.EmployeeLoan;
import com.erp.modules.hr.domain.entity.EmployeeRecurringItem;
import com.erp.modules.hr.domain.entity.EmploymentContract;
import com.erp.modules.hr.domain.entity.PayComponent;
import com.erp.modules.hr.domain.entity.PayrollRun;
import com.erp.modules.hr.domain.enums.EmploymentStatus;
import com.erp.modules.hr.domain.enums.FinalPayKind;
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
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.money.CurrencyCode;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * G-39 final pay for leavers (owner ruling 2026-12-23).
 *
 * <h2>Suggested lines — HR confirms each one</h2>
 * <ul>
 *   <li><b>Notice pay</b> (ELRA s.41): 7 days if notice falls in the first month of employment,
 *       otherwise 28 days for monthly-paid staff, or the contract's notice period when longer. Only
 *       when the employer ended the employment without the notice being served, and not on a
 *       misconduct dismissal.</li>
 *   <li><b>Leave encashment</b> (ELRA s.44(1)(d) with s.31): annual leave earned in the current
 *       leave year (which starts on the hire-date anniversary) up to the last day, less approved
 *       annual leave taken in it, × basic ÷ 22 — the same 22-day convention as unpaid leave.</li>
 *   <li><b>Severance</b> (ELRA s.42): 7 days' basic wage per completed year of service, at most 10
 *       years, when service is at least 12 months, the employer ended the employment and it was
 *       not for misconduct.</li>
 * </ul>
 * Notice pay and severance are counted in calendar days, so their daily rate is
 * {@code basic × 12 ÷ 365} — the same calendar-day basis as the joiner/leaver pro-rating.
 *
 * <h2>Confirming</h2>
 * A confirmed line becomes an ordinary one-off earning: an employee recurring item, under a pay
 * component HR picks, limited to the final month, whose note names its kind. Its PAYE / NSSF
 * treatment is whatever that pay component says — the system does not decide it. No schema.
 */
@Service
@Transactional
public class FinalPayServiceImpl implements FinalPayService {

    /** Same working-day convention as unpaid leave (owner ruling G-02, 2026-12-23). */
    static final int LEAVE_DAY_DIVISOR = 22;
    static final int NOTICE_DAYS_FIRST_MONTH = 7;
    static final int NOTICE_DAYS_MONTHLY = 28;
    static final int SEVERANCE_DAYS_PER_YEAR = 7;
    static final int SEVERANCE_MAX_YEARS = 10;
    static final String ANNUAL_LEAVE_CODE = "ANNUAL";
    static final BigDecimal DEFAULT_ANNUAL_LEAVE_DAYS = new BigDecimal("28");

    private static final Set<PayrollRunStatus> CLOSED_RUN =
            EnumSet.of(PayrollRunStatus.POSTED, PayrollRunStatus.PAID);

    private final EmployeeRepository              employees;
    private final EmploymentContractRepository    contracts;
    private final EmployeeLoanRepository          loans;
    private final LeaveTypeRepository             leaveTypes;
    private final LeaveRequestRepository          leaveRequests;
    private final PayComponentRepository          payComponents;
    private final EmployeeRecurringItemRepository recurringItems;
    private final PayrollRunRepository            runs;
    private final ScopeGuard                      scopeGuard;
    private final AuditService                    audit;

    public FinalPayServiceImpl(EmployeeRepository employees,
                               EmploymentContractRepository contracts,
                               EmployeeLoanRepository loans,
                               LeaveTypeRepository leaveTypes,
                               LeaveRequestRepository leaveRequests,
                               PayComponentRepository payComponents,
                               EmployeeRecurringItemRepository recurringItems,
                               PayrollRunRepository runs,
                               ScopeGuard scopeGuard,
                               AuditService audit) {
        this.employees      = employees;
        this.contracts      = contracts;
        this.loans          = loans;
        this.leaveTypes     = leaveTypes;
        this.leaveRequests  = leaveRequests;
        this.payComponents  = payComponents;
        this.recurringItems = recurringItems;
        this.runs           = runs;
        this.scopeGuard     = scopeGuard;
        this.audit          = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public FinalPayDto suggest(String employeeUid, boolean noticeServed, boolean resigned, boolean misconduct) {
        Employee emp = requireLeaver(employeeUid);
        return build(emp, noticeServed, resigned, misconduct);
    }

    @Override
    public FinalPayDto confirm(String employeeUid, ConfirmFinalPayRequest req) {
        RequestContext.Principal p = RequestContext.get();
        Employee emp = requireLeaver(employeeUid);
        Long companyId = emp.getCompanyId();
        YearMonth finalMonth = YearMonth.from(emp.getTerminationDate());
        PayrollRun run = finalRun(companyId, finalMonth).orElse(null);
        if (run != null && CLOSED_RUN.contains(run.getStatus())) {
            throw new ConflictException("The payroll for " + monthName(finalMonth) + " is already posted,"
                    + " so final-pay lines can no longer be added to it. Pay any balance separately and"
                    + " ask your accountant to record it.");
        }

        // Validate everything before changing anything.
        Map<FinalPayKind, PayComponent> componentByKind = new EnumMap<>(FinalPayKind.class);
        for (ConfirmFinalPayRequest.Line l : req.lines()) {
            if (componentByKind.containsKey(l.kind())) {
                throw new IllegalArgumentException("Each final-pay line can only be confirmed once.");
            }
            PayComponent pc = payComponents.findByUid(l.payComponentUid())
                    .filter(c -> companyId.equals(c.getCompanyId()))
                    .orElseThrow(() -> NotFoundException.of("PayComponent", l.payComponentUid()));
            if (pc.getKind() != PayComponentKind.EARNING || pc.getBasis() != PayComponentBasis.FIXED
                    || !pc.isActive()) {
                throw new IllegalArgumentException("Pick an active earning pay component with a fixed"
                        + " amount for " + label(l.kind()).toLowerCase(Locale.ROOT) + ".");
            }
            componentByKind.put(l.kind(), pc);
        }

        // Replace what was confirmed before.
        List<EmployeeRecurringItem> previous = recurringItems.findByCompanyIdAndEmployeeId(companyId, emp.getId())
                .stream().filter(FinalPayNotes::isFinalPay).toList();
        recurringItems.deleteAll(previous);
        recurringItems.flush();

        // Effective over the final month only — and its pay date, wherever that falls. The leaver is
        // on no later payroll, so the window cannot pay these lines twice.
        LocalDate from = finalMonth.atDay(1);
        LocalDate to   = finalMonth.plusMonths(1).atEndOfMonth();
        if (run != null && run.getPayDate().isBefore(from)) from = run.getPayDate();
        if (run != null && run.getPayDate().isAfter(to))     to   = run.getPayDate();

        Map<String, Object> detail = new LinkedHashMap<>();
        for (ConfirmFinalPayRequest.Line l : req.lines()) {
            PayComponent pc = componentByKind.get(l.kind());
            BigDecimal amount = l.amount().setScale(0, RoundingMode.HALF_UP);
            EmployeeRecurringItem item = new EmployeeRecurringItem(companyId, emp.getId(), pc.getId(),
                    amount, from, to, p.userId());
            item.setNote(FinalPayNotes.noteFor(l.kind()));
            recurringItems.save(item);
            detail.put(l.kind().name(), amount.toPlainString());
        }
        detail.put("terminationDate", emp.getTerminationDate().toString());
        detail.put("noticeServed", req.noticeServed());
        detail.put("resigned", req.resigned());
        detail.put("misconduct", req.misconduct());
        detail.put("withdrawn", previous.size());
        audit.record(AuditEvent.of(AuditActions.HR_FINAL_PAY_CONFIRM, "employees", emp.getId(), emp.getUid())
                .detail(detail));

        return build(emp, req.noticeServed(), req.resigned(), req.misconduct());
    }

    // -------------------------------------------------------------------------

    private FinalPayDto build(Employee emp, boolean noticeServed, boolean resigned, boolean misconduct) {
        Long companyId = emp.getCompanyId();
        LocalDate hired = emp.getHireDate();
        LocalDate lastDay = emp.getTerminationDate();
        EmploymentContract contract = contracts.findByCompanyIdAndEmployeeId(companyId, emp.getId()).stream()
                .filter(c -> !c.getStartDate().isAfter(lastDay))
                .max(Comparator.comparing(EmploymentContract::getStartDate))
                .orElseThrow(() -> new ConflictException(
                        "This employee has no contract, so their final pay cannot be worked out."));
        BigDecimal basic = contract.getBaseSalaryAmount();

        Period service = Period.between(hired, lastDay.plusDays(1));
        int completedYears = service.getYears();
        long serviceMonths = service.toTotalMonths();

        Map<FinalPayKind, EmployeeRecurringItem> confirmed = new EnumMap<>(FinalPayKind.class);
        for (EmployeeRecurringItem item : recurringItems.findByCompanyIdAndEmployeeId(companyId, emp.getId())) {
            FinalPayNotes.kindOf(item).ifPresent(k -> confirmed.put(k, item));
        }

        List<FinalPayLineDto> lines = new ArrayList<>();
        lines.add(withConfirmed(noticePay(contract, basic, serviceMonths, noticeServed, resigned, misconduct),
                confirmed));
        lines.add(withConfirmed(leaveEncashment(emp, basic, hired, lastDay), confirmed));
        lines.add(withConfirmed(severance(basic, completedYears, resigned, misconduct), confirmed));

        BigDecimal loanTotal = loans.findActiveWithBalance(companyId, emp.getId()).stream()
                .map(EmployeeLoan::getOutstandingAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        YearMonth finalMonth = YearMonth.from(lastDay);
        PayrollRun run = finalRun(companyId, finalMonth).orElse(null);
        boolean canConfirm = run == null || !CLOSED_RUN.contains(run.getStatus());

        List<String> notes = new ArrayList<>();
        notes.add("Final payroll: " + monthName(finalMonth) + ". It pays " + emp.getFirstName()
                + " up to the last day, " + lastDay + ", pro-rated by calendar days.");
        if (loanTotal.signum() > 0) {
            notes.add("Loans: " + money(loanTotal) + " is still owed. The final payroll deducts all of it,"
                    + " up to the net pay; anything left over is shown on the payroll line to recover"
                    + " outside payroll.");
        }
        if (run != null && !canConfirm) {
            notes.add("The " + monthName(finalMonth) + " payroll is already posted, so these lines can no"
                    + " longer be added to it.");
        } else if (run != null && run.getStatus() != PayrollRunStatus.DRAFT) {
            notes.add("After confirming, recalculate the " + monthName(finalMonth)
                    + " payroll so the lines are included.");
        }
        notes.add("Tax: each confirmed line is taxed (PAYE, NSSF, SDL, WCF) as the pay component you"
                + " choose is set up. Agree that set-up with your tax adviser.");
        notes.add("These are suggestions under the Employment and Labour Relations Act. Check them"
                + " against the contract and the reason for leaving before you confirm.");

        return new FinalPayDto(emp.getUid(), emp.getEmployeeNumber(), emp.getFullName(), hired, lastDay,
                emp.getTerminationReason(), basic, CurrencyCode.value(contract.getCurrency()),
                completedYears, noticeServed, resigned, misconduct,
                finalMonth.toString(), run == null ? null : run.getRunNumber(),
                run == null ? null : run.getStatus().name(), canConfirm, loanTotal, lines, notes);
    }

    /** ELRA s.41 notice; paid in lieu only when the employer ended it without notice being served. */
    private static FinalPayLineDto noticePay(EmploymentContract contract, BigDecimal basic, long serviceMonths,
                                             boolean noticeServed, boolean resigned, boolean misconduct) {
        int statutory = serviceMonths < 1 ? NOTICE_DAYS_FIRST_MONTH : NOTICE_DAYS_MONTHLY;
        Integer contractDays = contract.getNoticePeriodDays();
        int days = contractDays != null && contractDays > statutory ? contractDays : statutory;
        String source = days != statutory
                ? "Contract notice: " + days + " days (longer than the " + statutory + " days in ELRA s.41)"
                : serviceMonths < 1 ? "ELRA s.41: 7 days (notice in the first month of employment)"
                : "ELRA s.41: 28 days (paid monthly)";
        BigDecimal daily = calendarDaily(basic);
        if (noticeServed || resigned || misconduct) {
            String why = noticeServed ? "Notice was served, so nothing is owed in lieu."
                    : resigned ? "The employee resigned, so the employer owes no notice pay."
                    : "Dismissed for misconduct, so no notice pay is suggested.";
            return new FinalPayLineDto(FinalPayKind.NOTICE_PAY, label(FinalPayKind.NOTICE_PAY), false,
                    BigDecimal.valueOf(days), daily, BigDecimal.ZERO, source + ". " + why, null, null);
        }
        BigDecimal amount = byCalendarDays(basic, days);
        return new FinalPayLineDto(FinalPayKind.NOTICE_PAY, label(FinalPayKind.NOTICE_PAY), true,
                BigDecimal.valueOf(days), daily, amount,
                source + ". Notice not served, so pay in lieu: " + days + " days × " + money(daily)
                        + " (" + money(basic) + " × 12 ÷ 365) = " + money(amount) + ".", null, null);
    }

    /** Untaken annual leave in the current leave year (from the hire-date anniversary). */
    private FinalPayLineDto leaveEncashment(Employee emp, BigDecimal basic, LocalDate hired, LocalDate lastDay) {
        Long companyId = emp.getCompanyId();
        BigDecimal entitlement = leaveTypes.findByCompanyIdAndCode(companyId, ANNUAL_LEAVE_CODE)
                .map(t -> t.getAnnualEntitlementDays())
                .filter(d -> d != null && d.signum() > 0)
                .orElse(DEFAULT_ANNUAL_LEAVE_DAYS);
        LocalDate yearStart = hired.plusYears(Period.between(hired, lastDay).getYears());
        LocalDate yearEnd = yearStart.plusYears(1).minusDays(1);
        long daysInYear = ChronoUnit.DAYS.between(yearStart, yearEnd) + 1;
        long daysWorked = ChronoUnit.DAYS.between(yearStart, lastDay) + 1;
        BigDecimal earned = entitlement.multiply(BigDecimal.valueOf(daysWorked))
                .divide(BigDecimal.valueOf(daysInYear), 2, RoundingMode.HALF_UP);
        BigDecimal taken = leaveRequests.sumApprovedDaysOfTypeStartingBetween(
                companyId, emp.getId(), ANNUAL_LEAVE_CODE, yearStart, lastDay);
        if (taken == null) taken = BigDecimal.ZERO;
        BigDecimal untaken = earned.subtract(taken).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal daily = basic.divide(BigDecimal.valueOf(LEAVE_DAY_DIVISOR), 2, RoundingMode.HALF_UP);
        BigDecimal amount = basic.multiply(untaken)
                .divide(BigDecimal.valueOf(LEAVE_DAY_DIVISOR), 0, RoundingMode.HALF_UP);
        String basis = "Leave year from " + yearStart + ": earned " + days(earned) + " of "
                + days(entitlement) + " days, taken " + days(taken) + ", so " + days(untaken) + " days × "
                + money(daily) + " (" + money(basic) + " ÷ " + LEAVE_DAY_DIVISOR + ") = " + money(amount)
                + ". Leave left over from earlier years is not tracked here; add it if it is owed.";
        return new FinalPayLineDto(FinalPayKind.LEAVE_ENCASHMENT, label(FinalPayKind.LEAVE_ENCASHMENT),
                untaken.signum() > 0, untaken, daily, amount, basis, null, null);
    }

    /** ELRA s.42 severance. */
    private static FinalPayLineDto severance(BigDecimal basic, int completedYears,
                                             boolean resigned, boolean misconduct) {
        BigDecimal daily = calendarDaily(basic);
        String why = completedYears < 1 ? "Less than 12 months' service, so no severance (ELRA s.42)."
                : resigned ? "The employee resigned; severance is due only when the employer ends the"
                        + " employment (ELRA s.42)."
                : misconduct ? "Terminated for misconduct, so no severance (ELRA s.42(3))."
                : null;
        if (why != null) {
            return new FinalPayLineDto(FinalPayKind.SEVERANCE, label(FinalPayKind.SEVERANCE), false,
                    BigDecimal.ZERO, daily, BigDecimal.ZERO, why, null, null);
        }
        int years = Math.min(completedYears, SEVERANCE_MAX_YEARS);
        int days = SEVERANCE_DAYS_PER_YEAR * years;
        BigDecimal amount = byCalendarDays(basic, days);
        String basis = "ELRA s.42: 7 days' basic wage × " + years + " completed year" + (years == 1 ? "" : "s")
                + (completedYears > SEVERANCE_MAX_YEARS ? " (at most 10)" : "") + " = " + days
                + " days × " + money(daily) + " (" + money(basic) + " × 12 ÷ 365) = " + money(amount)
                + ". Not due if the employee unreasonably refused other work offered (s.42(3)) — check"
                + " before confirming.";
        return new FinalPayLineDto(FinalPayKind.SEVERANCE, label(FinalPayKind.SEVERANCE), true,
                BigDecimal.valueOf(days), daily, amount, basis, null, null);
    }

    private FinalPayLineDto withConfirmed(FinalPayLineDto s, Map<FinalPayKind, EmployeeRecurringItem> confirmed) {
        EmployeeRecurringItem item = confirmed.get(s.kind());
        if (item == null) {
            return s;
        }
        String component = payComponents.findByCompanyId(item.getCompanyId()).stream()
                .filter(pc -> pc.getId().equals(item.getPayComponentId()))
                .map(PayComponent::getName).findFirst().orElse(null);
        return new FinalPayLineDto(s.kind(), s.label(), s.applicable(), s.days(), s.dailyRate(), s.amount(),
                s.basis(), item.getAmountOrPercent().setScale(0, RoundingMode.HALF_UP), component);
    }

    private Optional<PayrollRun> finalRun(Long companyId, YearMonth month) {
        return runs.findActiveForPeriod(companyId, (short) month.getYear(), (short) month.getMonthValue())
                .stream().findFirst();
    }

    private Employee requireLeaver(String employeeUid) {
        Employee emp = employees.findByUid(employeeUid)
                .orElseThrow(() -> NotFoundException.of("Employee", employeeUid));
        scopeGuard.assertCanActIn(RequestContext.get(), emp.getCompanyId());
        if (emp.getStatus() != EmploymentStatus.TERMINATED) {
            throw new ConflictException("This employee has not left yet. Terminate their contract with a"
                    + " last working day first, then work out the final pay.");
        }
        if (emp.getTerminationDate() == null) {
            throw new ConflictException("No last working day is recorded for this employee, so their"
                    + " final pay cannot be worked out here.");
        }
        return emp;
    }

    // -------------------------------------------------------------------------

    static String label(FinalPayKind kind) {
        return switch (kind) {
            case NOTICE_PAY       -> "Notice pay";
            case LEAVE_ENCASHMENT -> "Leave encashment";
            case SEVERANCE        -> "Severance pay";
        };
    }

    /** Daily basic for calendar-day periods: basic × 12 ÷ 365. */
    private static BigDecimal calendarDaily(BigDecimal basic) {
        return basic.multiply(BigDecimal.valueOf(12)).divide(BigDecimal.valueOf(365), 2, RoundingMode.HALF_UP);
    }

    /** {@code basic × 12 × days ÷ 365}, to whole shillings (rounded once, not per day). */
    private static BigDecimal byCalendarDays(BigDecimal basic, int days) {
        return basic.multiply(BigDecimal.valueOf(12L * days))
                .divide(BigDecimal.valueOf(365), 0, RoundingMode.HALF_UP);
    }

    private static String money(BigDecimal v) {
        return String.format(Locale.ROOT, "%,.2f", v);
    }

    private static String days(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String monthName(YearMonth m) {
        return m.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + m.getYear();
    }
}
