package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** The velocity (sales-speed) suggestion on the Reorder Report (G-51). */
class ReorderVelocityTest {

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    @Test
    void averageDailySales_isNetSoldOverTheWindow() {
        assertThat(ReorderReportQuery.averageDailySales(bd("90"), 30)).isEqualByComparingTo("3");
        assertThat(ReorderReportQuery.averageDailySales(bd("10"), 3)).isEqualByComparingTo("3.3333");
    }

    @Test
    void averageDailySales_isZeroWhenReturnsOutranSales() {
        assertThat(ReorderReportQuery.averageDailySales(bd("-4"), 30)).isEqualByComparingTo("0");
        assertThat(ReorderReportQuery.averageDailySales(null, 30)).isEqualByComparingTo("0");
    }

    @Test
    void suggestion_coversTheDaysLessWhatIsHeldOrderedOrOnTheRoad() {
        // 3/day x 19 days = 57; less 25 on hand, 20 on order, 6 in transit = 6.
        assertThat(ReorderReportQuery.velocitySuggestedQty(bd("3"), 19, bd("25"), bd("20"), bd("6")))
                .isEqualByComparingTo("6");
    }

    @Test
    void suggestion_roundsUpToAWholeUnit() {
        assertThat(ReorderReportQuery.velocitySuggestedQty(bd("1.1"), 10, bd("0"), bd("0"), bd("0")))
                .isEqualByComparingTo("11");
        assertThat(ReorderReportQuery.velocitySuggestedQty(bd("0.25"), 7, bd("1"), null, null))
                .isEqualByComparingTo("1");
    }

    @Test
    void suggestion_isNeverNegative_andNegativeStockIsMadeUp() {
        assertThat(ReorderReportQuery.velocitySuggestedQty(bd("1"), 5, bd("40"), bd("0"), bd("0")))
                .isEqualByComparingTo("0");
        assertThat(ReorderReportQuery.velocitySuggestedQty(bd("1"), 5, bd("-3"), bd("0"), bd("0")))
                .isEqualByComparingTo("8");
    }

    @Test
    void settings_defaultAndValidate() {
        ReorderReportQuery.Velocity d = ReorderReportQuery.Velocity.of(null, null, null);
        assertThat(d.windowDays()).isEqualTo(30);
        assertThat(d.bufferDays()).isEqualTo(7);
        assertThat(d.leadTimeDays()).isNull();

        assertThatThrownBy(() -> ReorderReportQuery.Velocity.of(0, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The sales window must be between 1 and 365 days.");
        assertThatThrownBy(() -> ReorderReportQuery.Velocity.of(30, -1, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The lead time must be between 0 and 365 days.");
        assertThatThrownBy(() -> ReorderReportQuery.Velocity.of(30, null, 400))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The buffer must be between 0 and 365 days.");
    }
}
