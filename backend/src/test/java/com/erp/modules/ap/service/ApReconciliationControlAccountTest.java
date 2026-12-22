package com.erp.modules.ap.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.gl.domain.dto.TrialBalanceDto;
import com.erp.modules.gl.domain.dto.TrialBalanceRowDto;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** INT-G18: the AP control account comes from the ACCOUNTS_PAYABLE posting-account mapping. */
class ApReconciliationControlAccountTest {

    private static TrialBalanceRowDto row(long id, String code, String net) {
        return new TrialBalanceRowDto(id, "u" + id, code, "acct " + code, null, null,
                BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal(net));
    }

    private static TrialBalanceDto tb(TrialBalanceRowDto... rows) {
        return new TrialBalanceDto(1L, null, "TZS", null, List.of(rows),
                BigDecimal.ZERO, BigDecimal.ZERO, "");
    }

    @Test
    void mappedAccountWinsOverTheSeededDefaultCode() {
        TrialBalanceDto tb = tb(row(20, "2100", "-100.00"), row(88, "2110", "-450.00"));
        assertThat(ApReconciliationQuery.controlNet(tb, 88L)).isEqualByComparingTo("-450.00");
    }

    @Test
    void noMappingFallsBackToTheSeededDefaultCode() {
        TrialBalanceDto tb = tb(row(20, "2100", "-100.00"), row(88, "2110", "-450.00"));
        assertThat(ApReconciliationQuery.controlNet(tb, null)).isEqualByComparingTo("-100.00");
    }
}
