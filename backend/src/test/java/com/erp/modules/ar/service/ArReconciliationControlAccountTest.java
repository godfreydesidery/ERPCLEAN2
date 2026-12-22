package com.erp.modules.ar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.ar.domain.dto.ArReconciliationDto;
import com.erp.modules.gl.domain.dto.GlConfigDto;
import com.erp.modules.gl.domain.dto.TrialBalanceDto;
import com.erp.modules.gl.domain.dto.TrialBalanceRowDto;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.gl.service.TrialBalanceQuery;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** INT-G18: the AR control account comes from the ACCOUNTS_RECEIVABLE posting-account mapping. */
class ArReconciliationControlAccountTest {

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
        TrialBalanceDto tb = tb(row(10, "1200", "500.00"), row(77, "1210", "800.00"));
        assertThat(ArReconciliationQuery.controlNet(tb, 77L)).isEqualByComparingTo("800.00");
    }

    @Test
    void noMappingFallsBackToTheSeededDefaultCode() {
        TrialBalanceDto tb = tb(row(10, "1200", "500.00"), row(77, "1210", "800.00"));
        assertThat(ArReconciliationQuery.controlNet(tb, null)).isEqualByComparingTo("500.00");
    }

    @Test
    void mappedAccountWithNoPostingsIsZero() {
        TrialBalanceDto tb = tb(row(10, "1200", "500.00"));
        assertThat(ArReconciliationQuery.controlNet(tb, 99L)).isEqualByComparingTo("0");
    }

    @Test
    void reconcileComparesTheSubLedgerToTheMappedAccount() {
        ArFxSplitQuery fx = mock(ArFxSplitQuery.class);
        CompanyRepository companies = mock(CompanyRepository.class);
        TrialBalanceQuery tbq = mock(TrialBalanceQuery.class);
        GlConfigService configs = mock(GlConfigService.class);
        Company company = mock(Company.class);
        when(company.getBaseCurrency()).thenReturn("TZS");
        when(companies.findById(1L)).thenReturn(Optional.of(company));
        when(fx.split(eq(1L), any())).thenReturn(
                new ArFxSplitQuery.Split(new BigDecimal("800.00"), List.of()));
        when(tbq.compute(1L)).thenReturn(tb(row(10, "1200", "0.00"), row(77, "1210", "800.00")));
        when(configs.list(1L)).thenReturn(List.of(
                new GlConfigDto(5L, "c5", 1L, GlConfigKey.ACCOUNTS_PAYABLE, 20L, "2100", "AP"),
                new GlConfigDto(6L, "c6", 1L, GlConfigKey.ACCOUNTS_RECEIVABLE, 77L, "1210", "AR")));

        ArReconciliationDto dto = new ArReconciliationQuery(fx, companies, tbq,
                mock(ScopeGuard.class), configs).reconcile(1L);

        assertThat(dto.glControlBalance()).isEqualByComparingTo("800.00");
        assertThat(dto.difference()).isEqualByComparingTo("0");
    }
}
