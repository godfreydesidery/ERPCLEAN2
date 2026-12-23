package com.erp.modules.ap.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.ap.domain.dto.ApUnconvertedAmountDto;
import com.erp.modules.gl.domain.dto.TrialBalanceRangeDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** G-59: the AP reconciliation as at a date — today's sub-ledger rolled back. */
class ApReconciliationAsAtQueryTest {

    @Test
    void laterBillsAndPaymentsAreBackedOut() {
        // Owed today 700. After the date: a bill of 1,000 (+) and a payment of 400 (−) → net +600,
        // so at the date 100 was owed.
        ApFxSplitQuery.Split today = new ApFxSplitQuery.Split(new BigDecimal("700.00"), List.of(
                new ApUnconvertedAmountDto("USD", new BigDecimal("10.00"), 1)));

        ApReconciliationAsAtQuery.Rolled r = ApReconciliationAsAtQuery.rollBack(today, List.of(
                new ApReconciliationAsAtQuery.Later("TZS", true, new BigDecimal("600.00"),
                        new BigDecimal("600.00"))));

        assertThat(r.baseTotal()).isEqualByComparingTo("100.00");
        assertThat(r.unconverted()).hasSize(1);
    }

    @Test
    void glSideReadsTheClosingCreditOfTheControlAccount() {
        TrialBalanceRangeDto tb = new TrialBalanceRangeDto(1L, null, "TZS", null,
                LocalDate.of(2026, 11, 30), null, null, "", List.of(
                        new TrialBalanceRangeDto.Row(20L, "u20", "2100", "AP", null, null,
                                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                                BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("650.00"))),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, "");

        // net debit − credit; the query flips the sign so a payable reads positive
        assertThat(ApReconciliationAsAtQuery.closingNet(tb, null, "2100"))
                .isEqualByComparingTo("-650.00");
    }
}
