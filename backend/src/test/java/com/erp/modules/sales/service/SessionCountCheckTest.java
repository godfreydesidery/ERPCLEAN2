package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.sales.domain.dto.SessionCountWarningDto;
import com.erp.modules.sales.domain.dto.SessionCountWarningDto.Code;
import com.erp.modules.sales.domain.enums.TenderType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** ADR-0092: what a wrong cash count looks like, and what a blind cashier is not told. */
class SessionCountCheckTest {

    private static final Map<TenderType, BigDecimal> TOOK_BOTH = Map.of(TenderType.CASH, bd("900"),
            TenderType.MOBILE_MONEY, bd("400"), TenderType.CARD, bd("250"));
    private static final Map<TenderType, BigDecimal> COUNTED_BOTH = Map.of(
            TenderType.MOBILE_MONEY, bd("400"), TenderType.CARD, bd("250"));

    @Test
    void overByOnePaymentType_orByAllOfThem_isNamed() {
        assertThat(only(check("1300", "400.00", TOOK_BOTH, COUNTED_BOTH, null)).tenderTypes())
                .containsExactly(TenderType.MOBILE_MONEY);
        assertThat(only(check("1550", "650", TOOK_BOTH, COUNTED_BOTH, null)).tenderTypes())
                .containsExactly(TenderType.MOBILE_MONEY, TenderType.CARD);
        assertThat(check("1301", "401", TOOK_BOTH, COUNTED_BOTH, null)).isEmpty();
        assertThat(check("500", "-400", TOOK_BOTH, COUNTED_BOTH, null)).as("short is not extra").isEmpty();
    }

    @Test
    void aCountThatAgrees_orAnEmptyDrawer_isNotQuestioned() {
        assertThat(check("400", "0.00", TOOK_BOTH, COUNTED_BOTH, "400")).isEmpty();
        assertThat(check("0", "-900", TOOK_BOTH, COUNTED_BOTH, "0")).isEmpty();
    }

    @Test
    void blind_theAnswerNeverDependsOnTheExpectedCash() {
        assertThat(check("1300", null, TOOK_BOTH, COUNTED_BOTH, null)).isEmpty();
        assertThat(only(check("400", null, TOOK_BOTH, COUNTED_BOTH, null)).code())
                .isEqualTo(Code.SAME_AS_OTHER_COUNT);
    }

    @Test
    void moneyTakenButNotCounted_isAskedFor_onlyWhenTheClientCountsIt() {
        assertThat(only(check("900", "0", TOOK_BOTH, Map.of(TenderType.CARD, bd("0")), null)))
                .satisfies(w -> assertThat(w.code()).isEqualTo(Code.OTHER_MONEY_NOT_COUNTED))
                .satisfies(w -> assertThat(w.tenderTypes()).containsExactly(TenderType.MOBILE_MONEY));
        assertThat(check("900", "0", TOOK_BOTH, null, null)).isEmpty();
    }

    @Test
    void theLastCount_matters_onlyWhenTheFloatDidNotIncludeIt() {
        assertThat(only(check("1365", "465", Map.of(), Map.of(), "465")).code())
                .isEqualTo(Code.LAST_COUNT_IN_CASH);
        assertThat(SessionCountCheck.check(bd("465"), null, bd("465"), Map.of(), Map.of(), bd("465")))
                .isEmpty();
    }

    private static List<SessionCountWarningDto> check(String cash, String variance,
            Map<TenderType, BigDecimal> takings, Map<TenderType, BigDecimal> counted, String last) {
        return SessionCountCheck.check(bd(cash), variance == null ? null : bd(variance),
                BigDecimal.ZERO, takings, counted, last == null ? null : bd(last));
    }

    private static SessionCountWarningDto only(List<SessionCountWarningDto> warnings) {
        assertThat(warnings).hasSize(1);
        return warnings.get(0);
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
