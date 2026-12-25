package com.erp.modules.ar.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.ar.domain.dto.ArUnconvertedAmountDto;
import com.erp.modules.gl.domain.dto.TrialBalanceRangeDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** G-59: the AR reconciliation as at a date — today's sub-ledger rolled back, GL closing balance. */
class ArReconciliationAsAtQueryTest {

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    @Test
    void noLaterMovements_isTodaysFigureExactly() {
        ArFxSplitQuery.Split today = new ArFxSplitQuery.Split(bd("1500.00"),
                List.of(new ArUnconvertedAmountDto("USD", bd("40.00"), 2)));

        ArReconciliationAsAtQuery.Rolled r = ArReconciliationAsAtQuery.rollBack(today, List.of());

        assertThat(r.baseTotal()).isEqualByComparingTo("1500.00");
        assertThat(r.unconverted()).containsExactly(new ArUnconvertedAmountDto("USD", bd("40.00"), 2));
    }

    @Test
    void laterReliableMovementsAreBackedOutAtTheirBaseValue() {
        // Today 1,500 owed. After the as-at date: an invoice of 2,000 (+) and a receipt of 800 (−),
        // net +1,200 → at the date the customer owed 300.
        ArFxSplitQuery.Split today = new ArFxSplitQuery.Split(bd("1500.00"), List.of());

        ArReconciliationAsAtQuery.Rolled r = ArReconciliationAsAtQuery.rollBack(today, List.of(
                new ArReconciliationAsAtQuery.Later("TZS", true, bd("1200.00"), bd("1200.00"))));

        assertThat(r.baseTotal()).isEqualByComparingTo("300.00");
    }

    @Test
    void laterUnreliableForeignMovementsAdjustTheirCurrencyLine_notTheBaseTotal() {
        ArFxSplitQuery.Split today = new ArFxSplitQuery.Split(bd("100.00"),
                List.of(new ArUnconvertedAmountDto("USD", bd("40.00"), 1)));

        ArReconciliationAsAtQuery.Rolled r = ArReconciliationAsAtQuery.rollBack(today, List.of(
                // a USD receipt of 40 after the date, still on the V62 fill: at the date 80 was open
                new ArReconciliationAsAtQuery.Later("USD", false, bd("-40.00"), bd("-40.00")),
                // a EUR item settled today that was open (25) at the date
                new ArReconciliationAsAtQuery.Later("EUR", false, bd("-25.00"), bd("-25.00"))));

        assertThat(r.baseTotal()).isEqualByComparingTo("100.00");
        assertThat(r.unconverted()).containsExactly(
                new ArUnconvertedAmountDto("EUR", bd("25.00"), 0),
                new ArUnconvertedAmountDto("USD", bd("80.00"), 1));
    }

    @Test
    void anUnconvertedCurrencyThatNetsToZeroAtTheDateIsDropped() {
        ArFxSplitQuery.Split today = new ArFxSplitQuery.Split(BigDecimal.ZERO,
                List.of(new ArUnconvertedAmountDto("USD", bd("40.00"), 1)));

        ArReconciliationAsAtQuery.Rolled r = ArReconciliationAsAtQuery.rollBack(today, List.of(
                new ArReconciliationAsAtQuery.Later("USD", false, bd("40.00"), bd("40.00"))));

        assertThat(r.unconverted()).isEmpty();
    }

    @Test
    void glSideIsTheClosingNetOfTheMappedAccount_elseTheDefaultCode() {
        TrialBalanceRangeDto tb = new TrialBalanceRangeDto(1L, null, "TZS", null,
                LocalDate.of(2026, 11, 30), null, null, "As at 2026-11-30", List.of(
                        row(10L, "1200", "900.00", "100.00"),
                        row(77L, "1210", "500.00", "50.00")),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, "");

        assertThat(ArReconciliationAsAtQuery.closingNet(tb, 77L, "1200"))
                .isEqualByComparingTo("450.00");
        assertThat(ArReconciliationAsAtQuery.closingNet(tb, null, "1200"))
                .isEqualByComparingTo("800.00");
        assertThat(ArReconciliationAsAtQuery.closingNet(tb, 99L, "1200"))
                .isEqualByComparingTo("0");
    }

    private static TrialBalanceRangeDto.Row row(Long id, String code, String closingDr,
                                                String closingCr) {
        return new TrialBalanceRangeDto.Row(id, "u" + id, code, "acct " + code, null, null,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal(closingDr), new BigDecimal(closingCr));
    }
}
