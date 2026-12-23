package com.erp.modules.reporting.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.reporting.domain.dto.CashForecastWeekDto;
import com.erp.modules.reporting.service.CashForecastBuilder.PayrollPlan;
import com.erp.modules.reporting.service.CashForecastBuilder.StandingPlan;
import com.erp.modules.reporting.service.CashForecastQuery.DatedAmount;
import com.erp.modules.reporting.service.CashForecastQuery.PayrollRunRow;
import com.erp.modules.reporting.service.CashForecastQuery.StandingOrderRow;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The forecast's pure projection rules (G-60) — no database. */
class CashForecastBuilderTest {

    private static final LocalDate START = LocalDate.of(2026, 12, 23); // a Wednesday
    private static final LocalDate END   = START.plusWeeks(8).minusDays(1);

    @Test
    void weeks_runningBalance_overdueInWeekOne_beyondHorizonIgnored() {
        List<CashForecastWeekDto> rows = CashForecastBuilder.weeks(START, 3, bd("1000"),
                List.of(new DatedAmount(START.minusDays(40), bd("100"), 2),   // overdue → week 1
                        new DatedAmount(START.plusDays(8), bd("50"), 1),      // week 2
                        new DatedAmount(START.plusDays(30), bd("999"), 1)),   // beyond 3 weeks
                List.of(new DatedAmount(START.plusDays(6), bd("10"), 1)),     // last day of week 1
                List.of(new DatedAmount(START.plusDays(14), bd("300"), 1)),   // week 3
                List.of(new DatedAmount(START, bd("200"), 1)));

        assertThat(rows).hasSize(3);
        CashForecastWeekDto w1 = rows.get(0);
        assertThat(w1.fromDate()).isEqualTo(START);
        assertThat(w1.toDate()).isEqualTo(START.plusDays(6));
        assertThat(w1.customerReceipts()).isEqualByComparingTo("100");
        assertThat(w1.standingOrderReceipts()).isEqualByComparingTo("10");
        assertThat(w1.payrollPayments()).isEqualByComparingTo("200");
        assertThat(w1.closingBalance()).isEqualByComparingTo("910");
        assertThat(rows.get(1).openingBalance()).isEqualByComparingTo("910");
        assertThat(rows.get(1).closingBalance()).isEqualByComparingTo("960");
        assertThat(rows.get(2).supplierPayments()).isEqualByComparingTo("300");
        assertThat(rows.get(2).closingBalance()).isEqualByComparingTo("660");
    }

    @Test
    void payroll_scheduledRunsOnPayDate_andLastPaidMonthProjectedOnSameDay() {
        List<PayrollRunRow> runs = List.of(
                new PayrollRunRow(2026, 11, LocalDate.of(2026, 11, 28), "PAID", bd("5000")),
                new PayrollRunRow(2026, 12, LocalDate.of(2026, 12, 28), "APPROVED", bd("5200")));

        PayrollPlan plan = CashForecastBuilder.planPayroll(runs, START, END);

        assertThat(plan.scheduled()).containsExactly(
                new DatedAmount(LocalDate.of(2026, 12, 28), bd("5200"), 1));
        // December has a run, so only January (and February, if inside the horizon) are projected.
        assertThat(plan.projected()).containsExactly(
                new DatedAmount(LocalDate.of(2027, 1, 28), bd("5000"), 1));
        assertThat(plan.basis()).contains("2026-11").contains("day 28");
    }

    @Test
    void payroll_draftMonthIsProjected_passedPayDayLandsOnStart() {
        List<PayrollRunRow> runs = List.of(
                new PayrollRunRow(2026, 11, LocalDate.of(2026, 11, 20), "POSTED", bd("700")),
                new PayrollRunRow(2026, 12, LocalDate.of(2026, 12, 20), "DRAFT", bd("0")));

        PayrollPlan plan = CashForecastBuilder.planPayroll(runs, START, END);

        // November is POSTED but not paid → scheduled; its pay date has passed → on the start date.
        assertThat(plan.scheduled()).containsExactly(new DatedAmount(START, bd("700"), 1));
        // December only has a draft: projected, and its pay day (20th) has passed → start date.
        assertThat(plan.projected()).first().isEqualTo(new DatedAmount(START, bd("700"), 1));
        assertThat(plan.projected()).contains(new DatedAmount(LocalDate.of(2027, 1, 20), bd("700"), 1));
    }

    @Test
    void payroll_nothingProjected_whenNoneSettled_orLastIsTooOld() {
        assertThat(CashForecastBuilder.planPayroll(List.of(), START, END).projected()).isEmpty();
        PayrollPlan old = CashForecastBuilder.planPayroll(List.of(
                new PayrollRunRow(2026, 6, LocalDate.of(2026, 6, 28), "PAID", bd("900"))), START, END);
        assertThat(old.projected()).isEmpty();
        assertThat(old.basis()).contains("too old");
    }

    @Test
    void standingOrders_repeatOnSchedule_stopAtEndOrMax_skipForeignCurrency() {
        List<StandingOrderRow> orders = List.of(
                // weekly, overdue run lands on start, then every 7 days from its own date
                new StandingOrderRow(START.minusDays(2), null, "WEEKLY", 0, null, "TZS", bd("100")),
                // monthly with an end date inside the horizon → one run
                new StandingOrderRow(START.plusDays(3), START.plusDays(20), "MONTHLY", 0, null, "TZS", bd("50")),
                // already generated its maximum
                new StandingOrderRow(START.plusDays(1), null, "DAILY", 5, 5, "TZS", bd("1")),
                // another currency
                new StandingOrderRow(START, null, "WEEKLY", 0, null, "USD", bd("10")));

        StandingPlan plan = CashForecastBuilder.planStandingOrders(orders, "TZS", START, END);

        assertThat(plan.foreignSkipped()).isEqualTo(1);
        List<DatedAmount> weekly = plan.occurrences().stream()
                .filter(d -> d.amount().compareTo(bd("100")) == 0).toList();
        assertThat(weekly.get(0).date()).isEqualTo(START);
        assertThat(weekly.get(1).date()).isEqualTo(START.plusDays(5));
        assertThat(weekly).hasSize(9); // Dec 21(→23), Dec 28 … Feb 15
        assertThat(plan.occurrences().stream().filter(d -> d.amount().compareTo(bd("50")) == 0))
                .hasSize(1);
        assertThat(plan.occurrences().stream().filter(d -> d.amount().compareTo(bd("1")) == 0))
                .isEmpty();
    }

    @Test
    void advance_followsTheSchedulerCadence() {
        LocalDate d = LocalDate.of(2026, 1, 31);
        assertThat(CashForecastBuilder.advance(d, "DAILY")).isEqualTo(LocalDate.of(2026, 2, 1));
        assertThat(CashForecastBuilder.advance(d, "BIWEEKLY")).isEqualTo(LocalDate.of(2026, 2, 14));
        assertThat(CashForecastBuilder.advance(d, "MONTHLY")).isEqualTo(LocalDate.of(2026, 2, 28));
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
