package com.erp.modules.hr.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.hr.domain.dto.PayrollGlReconLineDto;
import com.erp.modules.hr.domain.dto.PayrollGlReconRunDto;
import com.erp.modules.hr.domain.enums.PayrollRunStatus;
import com.erp.modules.hr.service.PayrollGlReconciliationQuery.Component;
import com.erp.modules.hr.service.PayrollGlReconciliationQuery.RunTotals;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** G-59: one payroll run tied out to its GL journals, account by account. */
class PayrollGlReconciliationQueryTest {

    // Accounts: 6100 salary, 6110 employer statutory, 2500 PAYE, 2510 NSSF, 2520 WCF, 2530 SDL,
    // 2540 HESLB, 2550 net wages, 1450 staff loans.
    private static final Map<Component, Long> MAPPED = new EnumMap<>(Map.of(
            Component.GROSS_PAY, 6100L, Component.EMPLOYER_STATUTORY, 6110L,
            Component.PAYE, 2500L, Component.NSSF, 2510L, Component.WCF, 2520L,
            Component.SDL, 2530L, Component.HESLB, 2540L, Component.NET_WAGES, 2550L));

    private static final Map<Long, String[]> NAMES = new HashMap<>();

    static {
        NAMES.put(6100L, new String[] {"6100", "Salaries"});
        NAMES.put(2500L, new String[] {"2500", "PAYE payable"});
        NAMES.put(1450L, new String[] {"1450", "Staff loans"});
    }

    /** Gross 1,000,000: PAYE 100,000, NSSF 100,000 + 100,000, WCF 5,000, SDL 35,000, loan 50,000. */
    private static RunTotals run(PayrollRunStatus status) {
        return new RunTotals(1L, "RUN1", "PR-0001", 2026, 11, LocalDate.of(2026, 11, 30), status,
                "JE1", 1, bd("1000000"), bd("100000"), bd("100000"), bd("100000"), bd("5000"),
                bd("35000"), BigDecimal.ZERO, bd("750000"));
    }

    private static Map<Long, BigDecimal> loans() {
        Map<Long, BigDecimal> m = new LinkedHashMap<>();
        m.put(1450L, bd("50000"));
        return m;
    }

    /** What PayrollPostingHandler posts for that run, as net debit per account. */
    private static Map<Long, BigDecimal> postedJournal() {
        Map<Long, BigDecimal> gl = new LinkedHashMap<>();
        gl.put(6100L, bd("1000000"));
        gl.put(6110L, bd("140000"));
        gl.put(2500L, bd("-100000"));
        gl.put(2510L, bd("-200000"));
        gl.put(2520L, bd("-5000"));
        gl.put(2530L, bd("-35000"));
        gl.put(1450L, bd("-50000"));
        gl.put(2550L, bd("-750000"));
        return gl;
    }

    @Test
    void aCorrectlyPostedRunTiesOnEveryAccount() {
        PayrollGlReconRunDto dto = PayrollGlReconciliationQuery.tieOut(run(PayrollRunStatus.POSTED),
                loans(), MAPPED, postedJournal(), 1, NAMES);

        assertThat(dto.reconciled()).isTrue();
        assertThat(dto.totalDifference()).isEqualByComparingTo("0");
        assertThat(dto.deductionTotal()).isEqualByComparingTo("50000");
        assertThat(dto.note()).isNull();
        assertThat(dto.lines()).extracting(PayrollGlReconLineDto::components).containsExactly(
                "GROSS_PAY", "EMPLOYER_STATUTORY", "PAYE", "NSSF", "WCF", "SDL", "DEDUCTIONS",
                "NET_WAGES");
        PayrollGlReconLineDto paye = dto.lines().get(2);
        assertThat(paye.side()).isEqualTo("CREDIT");
        assertThat(paye.accountCode()).isEqualTo("2500");
        assertThat(paye.payrollAmount()).isEqualByComparingTo("100000");
        assertThat(paye.glAmount()).isEqualByComparingTo("100000");
    }

    @Test
    void aManualJournalAgainstTheRunShowsAsADifferenceOnItsAccounts() {
        Map<Long, BigDecimal> gl = postedJournal();
        gl.put(2500L, bd("-90000"));      // PAYE under-posted by 10,000
        gl.put(9999L, bd("-10000"));      // ...and the 10,000 landed on an unexpected account

        PayrollGlReconRunDto dto = PayrollGlReconciliationQuery.tieOut(run(PayrollRunStatus.PAID),
                loans(), MAPPED, gl, 1, NAMES);

        assertThat(dto.reconciled()).isFalse();
        assertThat(dto.totalDifference()).isEqualByComparingTo("20000");
        PayrollGlReconLineDto paye = dto.lines().stream()
                .filter(l -> "PAYE".equals(l.components())).findFirst().orElseThrow();
        assertThat(paye.difference()).isEqualByComparingTo("10000");
        PayrollGlReconLineDto other = dto.lines().stream()
                .filter(l -> "OTHER".equals(l.components())).findFirst().orElseThrow();
        assertThat(other.side()).isEqualTo("CREDIT");
        assertThat(other.payrollAmount()).isEqualByComparingTo("0");
        assertThat(other.glAmount()).isEqualByComparingTo("10000");
        assertThat(other.difference()).isEqualByComparingTo("-10000");
    }

    @Test
    void aPostedRunWithNoJournalIsFlagged_andEveryAmountIsADifference() {
        PayrollGlReconRunDto dto = PayrollGlReconciliationQuery.tieOut(run(PayrollRunStatus.POSTED),
                loans(), MAPPED, Map.of(), 0, NAMES);

        assertThat(dto.reconciled()).isFalse();
        assertThat(dto.note()).contains("No ledger journal");
        assertThat(dto.lines()).allSatisfy(l ->
                assertThat(l.difference()).isEqualByComparingTo(l.payrollAmount()));
    }

    @Test
    void aReversedRunIsExpectedToNetToNothing() {
        PayrollGlReconRunDto netted = PayrollGlReconciliationQuery.tieOut(
                run(PayrollRunStatus.REVERSED), loans(), MAPPED, Map.of(6100L, BigDecimal.ZERO), 2,
                NAMES);
        assertThat(netted.reconciled()).isTrue();
        assertThat(netted.lines()).isEmpty();
        assertThat(netted.note()).contains("reversed");

        PayrollGlReconRunDto missingReversal = PayrollGlReconciliationQuery.tieOut(
                run(PayrollRunStatus.REVERSED), loans(), MAPPED, postedJournal(), 1, NAMES);
        assertThat(missingReversal.reconciled()).isFalse();
        assertThat(missingReversal.note()).contains("not in the ledger");
    }

    @Test
    void anUnmappedLiabilityIsListedWithNoAccount() {
        Map<Component, Long> mapped = new EnumMap<>(MAPPED);
        mapped.remove(Component.SDL);
        Map<Long, BigDecimal> gl = postedJournal();
        gl.remove(2530L);

        PayrollGlReconRunDto dto = PayrollGlReconciliationQuery.tieOut(run(PayrollRunStatus.POSTED),
                loans(), mapped, gl, 1, NAMES);

        PayrollGlReconLineDto sdl = dto.lines().stream()
                .filter(l -> "SDL".equals(l.components())).findFirst().orElseThrow();
        assertThat(sdl.accountId()).isNull();
        assertThat(sdl.difference()).isEqualByComparingTo("35000");
        assertThat(dto.note()).contains("no GL account");
    }

    @Test
    void twoLiabilitiesOnOneAccountAreComparedTogether() {
        Map<Component, Long> mapped = new EnumMap<>(MAPPED);
        mapped.put(Component.WCF, 2530L);   // WCF and SDL share one account
        Map<Long, BigDecimal> gl = postedJournal();
        gl.remove(2520L);
        gl.put(2530L, bd("-40000"));

        PayrollGlReconRunDto dto = PayrollGlReconciliationQuery.tieOut(run(PayrollRunStatus.POSTED),
                loans(), mapped, gl, 1, NAMES);

        assertThat(dto.reconciled()).isTrue();
        assertThat(dto.lines()).extracting(PayrollGlReconLineDto::components)
                .contains("WCF, SDL");
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
