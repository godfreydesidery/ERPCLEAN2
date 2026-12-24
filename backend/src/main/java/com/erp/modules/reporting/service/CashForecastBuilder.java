package com.erp.modules.reporting.service;

import com.erp.modules.reporting.domain.dto.CashForecastDto;
import com.erp.modules.reporting.domain.dto.CashForecastInputDto;
import com.erp.modules.reporting.domain.dto.CashForecastWeekDto;
import com.erp.modules.reporting.domain.dto.StatementHeaderDto;
import com.erp.modules.reporting.service.CashForecastQuery.DatedAmount;
import com.erp.modules.reporting.service.CashForecastQuery.PayrollRunRow;
import com.erp.modules.reporting.service.CashForecastQuery.StandingOrderRow;
import com.erp.modules.reporting.service.CashForecastQuery.Total;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds the forward cash forecast (G-60, PG-14): week by week from the company's today, the
 * ledger's cash and bank balance plus what customers owe by due date, less what is owed to
 * suppliers by due date and payroll, plus active standing orders.
 *
 * <p><b>It is an estimate</b> and says so: it uses only documents and patterns already in the
 * system, and it lists every input it used and the obvious things it does not contain (statutory
 * payments, till sales not yet made, purchase orders not yet billed).
 *
 * <p>The projection rules are static and pure so they are unit-tested without a database:
 * <ul>
 *   <li><b>Overdue</b> items (due before the start) land in week 1 — still expected, and this
 *       week is the earliest they can now move. They are listed separately in the inputs.
 *   <li><b>Payroll, scheduled:</b> a run that is calculated, approved or posted but not yet paid
 *       goes out on its pay date (week 1 if that date has passed).
 *   <li><b>Payroll, projected:</b> for a month in the horizon with no run yet, the net pay of the
 *       latest posted or paid month is repeated on the same day of the month — only when that month
 *       is recent (within {@value #PAYROLL_PATTERN_MONTHS} months), so a company that stopped
 *       running payroll here is not given a phantom one.
 *   <li><b>Standing orders</b> are repeated on their schedule at their order-line price; cash is
 *       assumed on the order date (credit terms are not applied).
 * </ul>
 */
@Component
@Transactional(readOnly = true)
public class CashForecastBuilder {

    public static final int DEFAULT_WEEKS = 8;
    public static final int MAX_WEEKS     = 26;

    /** How recent the last posted/paid payroll must be for it to be projected forward. */
    static final int PAYROLL_PATTERN_MONTHS = 2;

    private static final Set<String> PAYROLL_SCHEDULED = Set.of("CALCULATED", "APPROVED", "POSTED");
    private static final Set<String> PAYROLL_SETTLED   = Set.of("POSTED", "PAID");

    static final List<String> NOT_INCLUDED = List.of(
            "VAT, PAYE, NSSF, SDL, WCF and other tax or statutory payments.",
            "Till (POS) and counter cash sales that have not happened yet.",
            "Purchase orders and goods received that have not been billed yet.",
            "Loan repayments, asset purchases and owner drawings that are not entered as supplier "
                    + "bills.",
            "Customer receipts and supplier payments already recorded but not yet allocated to an "
                    + "invoice or bill.");

    private final CashForecastQuery             query;
    private final AccountMovementQuery          movementQuery;
    private final CashEquivalentAccountResolver cashAccounts;

    public CashForecastBuilder(CashForecastQuery query,
                               AccountMovementQuery movementQuery,
                               CashEquivalentAccountResolver cashAccounts) {
        this.query         = query;
        this.movementQuery = movementQuery;
        this.cashAccounts  = cashAccounts;
    }

    /**
     * {@code assertCanActIn} and the scope resolution must already have run.
     *
     * @param start the company's today
     * @param weeks 1..{@value #MAX_WEEKS}
     */
    public CashForecastDto build(Long companyId, String companyName, String currency,
                                 StatementScope scope, LocalDate start, int weeks) {
        LocalDate end = start.plusWeeks(weeks).minusDays(1);

        // Opening cash: the ledger balance of every GL account linked to a cash/bank account, at
        // the start date — the same set the Cash-Flow Statement ties to.
        List<Long> cashIds = cashAccounts.cashAccountIds(companyId);
        Map<Long, BigDecimal[]> balances = movementQuery.cumulativeByAccountAsAt(companyId, scope, start);
        BigDecimal opening = BigDecimal.ZERO;
        for (Long id : cashIds) {
            BigDecimal[] dc = balances.get(id);
            if (dc != null) {
                opening = opening.add(dc[0].subtract(dc[1]));
            }
        }

        List<DatedAmount> ar = query.receivablesDueBy(companyId, scope, end);
        List<DatedAmount> ap = query.payablesDueBy(companyId, scope, end);
        PayrollPlan payroll = planPayroll(query.payrollRuns(companyId, scope), start, end);
        StandingPlan standing = planStandingOrders(
                query.standingOrders(companyId, scope, end), currency, start, end);

        List<DatedAmount> payrollAll = new ArrayList<>(payroll.scheduled());
        payrollAll.addAll(payroll.projected());
        List<CashForecastWeekDto> rows = weeks(start, weeks, opening, ar, standing.occurrences(),
                ap, payrollAll);

        BigDecimal receipts = BigDecimal.ZERO;
        BigDecimal payments = BigDecimal.ZERO;
        BigDecimal lowest   = null;
        LocalDate  lowestAt = null;
        for (CashForecastWeekDto w : rows) {
            receipts = receipts.add(w.customerReceipts()).add(w.standingOrderReceipts());
            payments = payments.add(w.supplierPayments()).add(w.payrollPayments());
            if (lowest == null || w.closingBalance().compareTo(lowest) < 0) {
                lowest   = w.closingBalance();
                lowestAt = w.toDate();
            }
        }
        BigDecimal closing = rows.isEmpty() ? opening : rows.get(rows.size() - 1).closingBalance();

        List<CashForecastInputDto> inputs = new ArrayList<>();
        inputs.add(new CashForecastInputDto("OPENING_CASH", "Cash and bank balance today", opening,
                cashIds.size(), true,
                "General-ledger balance of every account linked to a cash or bank account, as at "
                        + start + "."));
        Split arSplit = split(ar, start);
        inputs.add(new CashForecastInputDto("AR_OVERDUE", "Customer invoices already overdue",
                arSplit.before().amount(), arSplit.before().count(), true,
                "Amount still owed on open invoices whose due date has passed. Counted in week 1."));
        inputs.add(new CashForecastInputDto("AR_DUE", "Customer invoices falling due",
                arSplit.inRange().amount(), arSplit.inRange().count(), true,
                "Amount still owed on open invoices, in the week each is due."));
        Total arLater = query.receivablesDueAfter(companyId, scope, end);
        inputs.add(new CashForecastInputDto("AR_LATER", "Customer invoices due after the forecast",
                arLater.amount(), arLater.count(), false, "Due after " + end + "; not in the weeks."));
        Total disputed = query.receivablesDisputed(companyId, scope);
        inputs.add(new CashForecastInputDto("AR_DISPUTED", "Customer invoices in dispute",
                disputed.amount(), disputed.count(), false,
                "Not counted on to be collected until the dispute is settled."));

        Split apSplit = split(ap, start);
        inputs.add(new CashForecastInputDto("AP_OVERDUE", "Supplier bills already overdue",
                apSplit.before().amount(), apSplit.before().count(), true,
                "Amount still owed on open bills whose due date has passed. Counted in week 1."));
        inputs.add(new CashForecastInputDto("AP_DUE", "Supplier bills falling due",
                apSplit.inRange().amount(), apSplit.inRange().count(), true,
                "Amount still owed on open bills, in the week each is due."));
        Total apLater = query.payablesDueAfter(companyId, scope, end);
        inputs.add(new CashForecastInputDto("AP_LATER", "Supplier bills due after the forecast",
                apLater.amount(), apLater.count(), false, "Due after " + end + "; not in the weeks."));
        Total held = query.payablesHeld(companyId, scope);
        inputs.add(new CashForecastInputDto("AP_HELD", "Supplier bills on hold",
                held.amount(), held.count(), false,
                "A price or quantity difference is not yet accepted, so the bill is not yet payable."));

        inputs.add(new CashForecastInputDto("PAYROLL_SCHEDULED", "Payroll runs not yet paid",
                sum(payroll.scheduled()), count(payroll.scheduled()), true,
                "Net pay of runs that are calculated, approved or posted, on their pay date."));
        inputs.add(new CashForecastInputDto("PAYROLL_PROJECTED", "Payroll projected",
                sum(payroll.projected()), count(payroll.projected()), true, payroll.basis()));

        inputs.add(new CashForecastInputDto("STANDING_ORDERS", "Standing orders",
                sum(standing.occurrences()), count(standing.occurrences()), true,
                "Active standing orders repeated on their schedule at their order price; cash is "
                        + "assumed on the order date (credit terms are not applied)."));
        if (standing.foreignSkipped() > 0) {
            inputs.add(new CashForecastInputDto("STANDING_ORDERS_FOREIGN",
                    "Standing orders in another currency", BigDecimal.ZERO,
                    standing.foreignSkipped(), false,
                    "Left out: the forecast is in " + currency + " and has no rate to convert them."));
        }

        StatementHeaderDto header = new StatementHeaderDto(
                companyId, companyName, currency,
                start + " – " + end, null,
                start, end, null,
                Instant.now(), scope.branchUid(), scope.label());
        return new CashForecastDto(header, true, start, weeks, opening, rows, receipts, payments,
                closing, lowest, lowestAt, inputs, NOT_INCLUDED);
    }

    // =========================================================================
    // Pure projection rules — unit-tested
    // =========================================================================

    /**
     * Places the dated flows into {@code weeks} weekly rows from {@code start}. A flow dated before
     * the start lands in week 1; one after the last week is ignored.
     */
    static List<CashForecastWeekDto> weeks(LocalDate start, int weeks, BigDecimal opening,
                                           List<DatedAmount> receipts, List<DatedAmount> standing,
                                           List<DatedAmount> payments, List<DatedAmount> payroll) {
        BigDecimal[][] buckets = new BigDecimal[weeks][4];
        for (BigDecimal[] b : buckets) {
            java.util.Arrays.fill(b, BigDecimal.ZERO);
        }
        place(buckets, start, receipts, 0);
        place(buckets, start, standing, 1);
        place(buckets, start, payments, 2);
        place(buckets, start, payroll,  3);

        List<CashForecastWeekDto> rows = new ArrayList<>(weeks);
        BigDecimal running = opening;
        for (int i = 0; i < weeks; i++) {
            BigDecimal[] b = buckets[i];
            BigDecimal net = b[0].add(b[1]).subtract(b[2]).subtract(b[3]);
            BigDecimal close = running.add(net);
            LocalDate from = start.plusWeeks(i);
            rows.add(new CashForecastWeekDto(i + 1, from, from.plusDays(6), running,
                    b[0], b[1], b[2], b[3], net, close));
            running = close;
        }
        return rows;
    }

    private static void place(BigDecimal[][] buckets, LocalDate start, List<DatedAmount> flows,
                              int slot) {
        for (DatedAmount f : flows) {
            long days = java.time.temporal.ChronoUnit.DAYS.between(start, f.date());
            int week = days < 0 ? 0 : (int) (days / 7);
            if (week >= buckets.length) {
                continue;
            }
            buckets[week][slot] = buckets[week][slot].add(f.amount());
        }
    }

    /** The scheduled and projected payroll outflows in [start, end]. */
    record PayrollPlan(List<DatedAmount> scheduled, List<DatedAmount> projected, String basis) {}

    /**
     * @param runs every non-reversed run of the scope, any order
     */
    static PayrollPlan planPayroll(List<PayrollRunRow> runs, LocalDate start, LocalDate end) {
        List<DatedAmount> scheduled = new ArrayList<>();
        // Months that already have a run past DRAFT: they are scheduled, paid or settled — never
        // projected on top.
        Set<YearMonth> covered = new java.util.HashSet<>();
        TreeMap<YearMonth, List<PayrollRunRow>> settledByMonth = new TreeMap<>();
        for (PayrollRunRow r : runs) {
            YearMonth ym = YearMonth.of(r.year(), r.month());
            if (!"DRAFT".equals(r.status())) {
                covered.add(ym);
            }
            if (PAYROLL_SCHEDULED.contains(r.status()) && !r.payDate().isAfter(end)) {
                LocalDate on = r.payDate().isBefore(start) ? start : r.payDate();
                scheduled.add(new DatedAmount(on, r.netTotal(), 1));
            }
            if (PAYROLL_SETTLED.contains(r.status())) {
                settledByMonth.computeIfAbsent(ym, k -> new ArrayList<>()).add(r);
            }
        }

        if (settledByMonth.isEmpty()) {
            return new PayrollPlan(scheduled, List.of(),
                    "Nothing projected: no payroll has been posted or paid yet.");
        }
        YearMonth lastMonth = settledByMonth.lastKey();
        YearMonth current   = YearMonth.from(start);
        if (lastMonth.isBefore(current.minusMonths(PAYROLL_PATTERN_MONTHS))) {
            return new PayrollPlan(scheduled, List.of(),
                    "Nothing projected: the last posted or paid payroll (" + lastMonth
                            + ") is too old to repeat.");
        }
        List<PayrollRunRow> last = settledByMonth.get(lastMonth);
        BigDecimal amount = last.stream().map(PayrollRunRow::netTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int payDay = last.stream().mapToInt(r -> r.payDate().getDayOfMonth()).max().orElse(28);

        List<DatedAmount> projected = new ArrayList<>();
        for (YearMonth m = current; !m.atDay(1).isAfter(end); m = m.plusMonths(1)) {
            if (covered.contains(m) || !m.isAfter(lastMonth)) {
                continue;
            }
            LocalDate on = m.atDay(Math.min(payDay, m.lengthOfMonth()));
            if (on.isAfter(end)) {
                continue;
            }
            if (on.isBefore(start)) {
                on = start; // this month's pay day has passed and no run exists yet
            }
            projected.add(new DatedAmount(on, amount, 1));
        }
        return new PayrollPlan(scheduled, projected,
                "Net pay of " + lastMonth + " (the latest posted or paid payroll) repeated on day "
                        + payDay + " of each later month that has no run yet. PAYE, NSSF and other "
                        + "deductions paid to the authorities are not included.");
    }

    /** Standing-order occurrences in [start, end], and how many orders were left out. */
    record StandingPlan(List<DatedAmount> occurrences, int foreignSkipped) {}

    static StandingPlan planStandingOrders(List<StandingOrderRow> orders, String baseCurrency,
                                           LocalDate start, LocalDate end) {
        List<DatedAmount> out = new ArrayList<>();
        int foreign = 0;
        for (StandingOrderRow o : orders) {
            if (baseCurrency != null && !baseCurrency.equalsIgnoreCase(o.currency())) {
                foreign++;
                continue;
            }
            if (o.valuePerRun().signum() == 0) {
                continue;
            }
            LocalDate d = o.nextRunDate();
            int generated = o.occurrencesGenerated();
            // Hard stop: a DAILY order over 26 weeks is 182 runs; never loop unbounded.
            for (int guard = 0; guard < 400 && !d.isAfter(end); guard++) {
                if (o.endDate() != null && d.isAfter(o.endDate())) {
                    break;
                }
                if (o.maxOccurrences() != null && generated >= o.maxOccurrences()) {
                    break;
                }
                out.add(new DatedAmount(d.isBefore(start) ? start : d, o.valuePerRun(), 1));
                generated++;
                d = advance(d, o.frequency());
            }
        }
        return new StandingPlan(out, foreign);
    }

    /** The same cadence the standing-order scheduler uses. */
    static LocalDate advance(LocalDate d, String frequency) {
        return switch (frequency == null ? "" : frequency) {
            case "DAILY"    -> d.plusDays(1);
            case "WEEKLY"   -> d.plusWeeks(1);
            case "BIWEEKLY" -> d.plusWeeks(2);
            default         -> d.plusMonths(1);
        };
    }

    private record Split(Total before, Total inRange) {}

    private static Split split(List<DatedAmount> flows, LocalDate start) {
        BigDecimal b = BigDecimal.ZERO;
        BigDecimal r = BigDecimal.ZERO;
        int bc = 0;
        int rc = 0;
        for (DatedAmount f : flows) {
            if (f.date().isBefore(start)) {
                b = b.add(f.amount());
                bc += f.count();
            } else {
                r = r.add(f.amount());
                rc += f.count();
            }
        }
        return new Split(new Total(b, bc), new Total(r, rc));
    }

    private static BigDecimal sum(List<DatedAmount> flows) {
        return flows.stream().map(DatedAmount::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static int count(List<DatedAmount> flows) {
        return flows.stream().mapToInt(DatedAmount::count).sum();
    }
}
