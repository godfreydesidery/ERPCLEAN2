package com.erp.modules.sales.domain.enums;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Issue #598: a negative margin says why. */
class MarginNoteTest {

    private static MarginNote of(String margin, String vat, String gross) {
        return MarginNote.of(margin == null ? null : new BigDecimal(margin), new BigDecimal(vat),
                new BigDecimal(gross));
    }

    @Test
    void costTypedWithItsVat_isSuspected_whenAddingTheVatBackCoversIt() {
        // Sold at 1,180 with 180 VAT; cost typed as 1,100: 1,000 - 1,100 = -100.
        assertThat(of("-100", "180", "1180")).isEqualTo(MarginNote.COST_MAY_INCLUDE_VAT);
    }

    @Test
    void aLossLargerThanTheVat_orWithNoVat_isBelowCost() {
        assertThat(of("-200", "180", "1180")).isEqualTo(MarginNote.BELOW_COST);
        assertThat(of("-1", "0", "1000")).isEqualTo(MarginNote.BELOW_COST);
    }

    @Test
    void nothingCharged_isGivenFree() {
        assertThat(of("-500", "0", "0")).isEqualTo(MarginNote.GIVEN_FREE);
    }

    @Test
    void noReason_forAProfit_anUnknownCost_orMoreReturnedThanSold() {
        assertThat(of("10", "18", "118")).isNull();
        assertThat(of("0", "18", "118")).isNull();
        assertThat(of(null, "18", "118")).isNull();
        assertThat(of("-20", "-18", "-118")).isNull();
    }

    @Test
    void theSummaryCountsEachReason_andIsAbsentWithoutAny() {
        assertThat(MarginNote.summary(Arrays.asList(MarginNote.COST_MAY_INCLUDE_VAT, null,
                MarginNote.COST_MAY_INCLUDE_VAT, MarginNote.GIVEN_FREE)))
                .isEqualTo("Negative margins: given free (1), cost may include VAT (2)");
        assertThat(MarginNote.summary(Arrays.asList(null, null))).isNull();
        assertThat(MarginNote.summary(List.of())).isNull();
    }
}
