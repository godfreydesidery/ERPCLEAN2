package com.erp.modules.bi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.gl.domain.entity.FiscalPeriod;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** #563 W6: opening next year early must not push the real months off the revenue chart. */
class TrendPeriodsTest {

    private static List<FiscalPeriod> months(LocalDate first, int count) {
        List<FiscalPeriod> periods = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            FiscalPeriod period = mock(FiscalPeriod.class);
            when(period.getStartDate()).thenReturn(first.plusMonths(i));
            periods.add(period);
        }
        return periods;
    }

    @Test
    void periodsThatHaveNotStartedAreLeftOut() {
        List<FiscalPeriod> twoYears = months(LocalDate.of(2026, 1, 1), 24);

        List<FiscalPeriod> shown = DashboardServiceImpl.lastStarted(twoYears, LocalDate.of(2026, 12, 27));

        assertThat(shown).containsExactlyElementsOf(twoYears.subList(0, 12));
    }

    @Test
    void theCurrentPeriodCountsFromItsFirstDay() {
        List<FiscalPeriod> periods = months(LocalDate.of(2026, 1, 1), 15);

        List<FiscalPeriod> shown = DashboardServiceImpl.lastStarted(periods, LocalDate.of(2027, 2, 1));

        assertThat(shown).containsExactlyElementsOf(periods.subList(2, 14));
    }

    @Test
    void aNewCompanyShowsWhatItHas() {
        assertThat(DashboardServiceImpl.lastStarted(List.of(), LocalDate.of(2026, 12, 27))).isEmpty();
        assertThat(DashboardServiceImpl.lastStarted(
                months(LocalDate.of(2026, 11, 1), 14), LocalDate.of(2026, 12, 27))).hasSize(2);
    }
}
