package com.erp.modules.hr.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.hr.domain.entity.PayeBand;
import com.erp.modules.hr.domain.entity.PayeBandSet;
import com.erp.modules.hr.domain.entity.StatutoryRateSet;
import com.erp.modules.hr.domain.enums.StatutoryRateType;
import com.erp.modules.hr.repository.PayeBandRepository;
import com.erp.modules.hr.repository.PayeBandSetRepository;
import com.erp.modules.hr.repository.StatutoryRateSetRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** PAYE base rules (G-01) against the seeded TZ 2025/26 bands, without a database. */
class StatutoryCalculatorTest {

    private static final LocalDate PAY_DATE = LocalDate.of(2025, 12, 1);
    private static final Long CO = 1L;

    private StatutoryCalculator calculator;

    @BeforeEach
    void setUp() {
        PayeBandSetRepository sets = mock(PayeBandSetRepository.class);
        PayeBandRepository bands = mock(PayeBandRepository.class);
        StatutoryRateSetRepository rates = mock(StatutoryRateSetRepository.class);

        PayeBandSet set = new PayeBandSet(CO, LocalDate.of(2025, 7, 1), new BigDecimal("270000"), "t", null);
        setUid(set, "PAYE-SET");
        when(sets.findInForce(any(), any())).thenReturn(List.of(set));
        when(bands.findByPayeBandSetIdOrderByBandNoAsc(any())).thenReturn(List.of(
                band(1, "0", "0", "0"), band(2, "270001", "8", "0"), band(3, "520001", "20", "20000"),
                band(4, "760001", "25", "68000"), band(5, "1000001", "30", "128000")));
        when(rates.findInForce(any(), any(), any())).thenReturn(List.of());
        when(rates.findInForce(any(), org.mockito.ArgumentMatchers.eq(StatutoryRateType.NSSF), any()))
                .thenReturn(List.of(new StatutoryRateSet(CO, StatutoryRateType.NSSF, LocalDate.of(2025, 7, 1),
                        new BigDecimal("10"), new BigDecimal("10"), "PENSIONABLE", null, null, "t", null)));
        calculator = new StatutoryCalculator(sets, bands, rates);
    }

    private static void setUid(Object entity, String uid) {
        try {
            var m = com.erp.platform.common.domain.UidEntity.class.getDeclaredMethod("setUid", String.class);
            m.setAccessible(true);
            m.invoke(entity, uid);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static PayeBand band(int no, String lower, String rate, String fixed) {
        return new PayeBand(1L, CO, (short) no, new BigDecimal(lower), new BigDecimal(rate),
                new BigDecimal(fixed), null);
    }

    @Test
    void paye_isOnTaxablePayLessEmployeeNssf_notOnGross() {
        // 800k gross, 10% NSSF = 80k → 720k: 20,000 + 199,999 × 20% = 59,999.80 → 60,000 (was 78,000)
        var r = calculator.computeForPeriod(CO, PAY_DATE, bd("800000"), bd("800000"), bd("800000"),
                bd("800000"), 20, true);
        assertThat(r.nssfEmployee()).isEqualByComparingTo("80000");
        assertThat(r.paye()).isEqualByComparingTo("60000");
    }

    @Test
    void nonTaxableAllowance_isExcludedFromPayeBase() {
        // gross 900k = 800k taxable + 100k non-taxable; NSSF 80k (on 800k pensionable) → base 720k
        var r = calculator.computeForPeriod(CO, PAY_DATE, bd("900000"), bd("800000"), bd("800000"),
                bd("800000"), 20, true);
        assertThat(r.paye()).isEqualByComparingTo("60000");
    }

    @Test
    void employeeNotInNssf_getsNoNssfDeductionFromPayeBase() {
        // 800k taxable, no NSSF deduction: 68,000 + 39,999 × 25% = 77,999.75 → 78,000
        var r = calculator.computeForPeriod(CO, PAY_DATE, bd("800000"), bd("800000"), bd("800000"),
                bd("800000"), 20, false);
        assertThat(r.paye()).isEqualByComparingTo("78000");
    }

    @Test
    void payeBase_neverGoesNegative() {
        var r = calculator.computeForPeriod(CO, PAY_DATE, bd("100000"), bd("0"), bd("100000"),
                bd("100000"), 20, true);
        assertThat(r.paye()).isEqualByComparingTo("0");
    }

    @Test
    void proRate_usesFixed22DayMonthRules() {
        assertThat(StatutoryCalculator.proRate(bd("1100000"), bd("11"), 22)).isEqualByComparingTo("550000");
        assertThat(StatutoryCalculator.proRate(bd("1100000"), BigDecimal.ZERO, 22)).isEqualByComparingTo("1100000");
        assertThat(StatutoryCalculator.proRate(bd("1100000"), bd("30"), 22)).isEqualByComparingTo("0");
        // multiply before dividing: a rounded factor (0.9091) gave 800,008 here
        assertThat(StatutoryCalculator.proRate(bd("880000"), bd("2"), 22)).isEqualByComparingTo("800000");
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
