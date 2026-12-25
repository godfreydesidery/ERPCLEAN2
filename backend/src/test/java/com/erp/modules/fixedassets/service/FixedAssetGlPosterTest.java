package com.erp.modules.fixedassets.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.fixedassets.domain.entity.AssetCategory;
import com.erp.modules.fixedassets.domain.entity.FixedAsset;
import com.erp.modules.fixedassets.domain.enums.AssetDisposalType;
import com.erp.modules.fixedassets.domain.enums.DepreciationMethod;
import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDraft.LineDraft;
import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingService;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Journal shape for FA disposal (revalued and not) and bill-sourced capitalisation. */
class FixedAssetGlPosterTest {

    private static final Long ASSET_ACCT = 10L;
    private static final Long ACCUM_ACCT = 11L;
    private static final Long CLEARING = 20L;
    private static final Long GAIN_LOSS = 21L;
    private static final Long RESERVE = 22L;
    private static final Long RETAINED = 23L;
    private static final Long PURCHASES = 24L;

    private GLPostingService posting;
    private FixedAssetGlPoster poster;
    private AssetCategory category;

    @BeforeEach
    void setUp() {
        posting = mock(GLPostingService.class);
        GLConfigResolver resolver = mock(GLConfigResolver.class);
        map(resolver, GlConfigKey.FIXED_ASSET_CLEARING, CLEARING);
        map(resolver, GlConfigKey.GAIN_LOSS_ON_DISPOSAL, GAIN_LOSS);
        map(resolver, GlConfigKey.REVALUATION_RESERVE, RESERVE);
        map(resolver, GlConfigKey.RETAINED_EARNINGS, RETAINED);
        map(resolver, GlConfigKey.PURCHASES, PURCHASES);
        poster = new FixedAssetGlPoster(posting, resolver);
        category = new AssetCategory(1L, "VEH", "Vehicles", DepreciationMethod.STRAIGHT_LINE, 60,
                null, ASSET_ACCT, ACCUM_ACCT, 12L, 1L);
    }

    private static void map(GLConfigResolver r, GlConfigKey key, Long id) {
        ChartOfAccount a = mock(ChartOfAccount.class);
        when(a.getId()).thenReturn(id);
        when(r.resolve(1L, key)).thenReturn(a);
    }

    private FixedAsset asset(String cost, String carrying, String accum, String reserve) {
        FixedAsset a = new FixedAsset(1L, 2L, "FA-0001", 3L, "Truck", new BigDecimal(cost),
                BigDecimal.ZERO, DepreciationMethod.STRAIGHT_LINE, 60, null,
                LocalDate.of(2025, 1, 1), LocalDate.of(2025, 1, 1), 1L);
        a.setCarryingCost(new BigDecimal(carrying));
        a.setAccumulatedDepreciation(new BigDecimal(accum));
        a.setRevaluationReserveBalance(new BigDecimal(reserve));
        return a;
    }

    private JournalEntryDraft dispose(FixedAsset a, String proceeds) {
        poster.postDisposal(a, category, AssetDisposalType.SALE, new BigDecimal(proceeds),
                LocalDate.of(2026, 6, 30), "DISP1", "TZS", 1L);
        ArgumentCaptor<JournalEntryDraft> c = ArgumentCaptor.forClass(JournalEntryDraft.class);
        verify(posting).post(c.capture());
        return c.getValue();
    }

    private static BigDecimal sum(JournalEntryDraft d, boolean debit) {
        return d.lines().stream()
                .map(l -> debit ? l.debitAmount() : l.creditAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal net(JournalEntryDraft d, Long acct) {
        return d.lines().stream().filter(l -> l.accountId().equals(acct))
                .map(l -> l.debitAmount().subtract(l.creditAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void disposal_nonRevalued_balances_noReserveLines() {
        // cost 1000, accum 400, NBV 600, sold for 700 -> gain 100
        JournalEntryDraft d = dispose(asset("1000", "1000", "400", "0"), "700");
        assertThat(sum(d, true)).isEqualByComparingTo(sum(d, false));
        assertThat(net(d, ASSET_ACCT)).isEqualByComparingTo("-1000");
        assertThat(net(d, GAIN_LOSS)).isEqualByComparingTo("-100");
        assertThat(d.lines()).noneMatch(l -> l.accountId().equals(RESERVE));
    }

    @Test
    void disposal_revaluedUp_balances_andReleasesReserveToRetainedEarnings() {
        // cost 1000, revalued up 300 (carrying 1300, reserve 300), accum 400 -> NBV 900, sold 800 -> loss 100
        JournalEntryDraft d = dispose(asset("1000", "1300", "400", "300"), "800");
        assertThat(sum(d, true)).isEqualByComparingTo(sum(d, false));
        assertThat(net(d, ASSET_ACCT)).isEqualByComparingTo("-1300");
        assertThat(net(d, GAIN_LOSS)).isEqualByComparingTo("100");
        assertThat(net(d, RESERVE)).isEqualByComparingTo("300");
        assertThat(net(d, RETAINED)).isEqualByComparingTo("-300");
    }

    @Test
    void disposal_revaluedDown_balances() {
        // cost 1000, revalued down 200 (carrying 800), accum 300 -> NBV 500, written off (0) -> loss 500
        JournalEntryDraft d = dispose(asset("1000", "800", "300", "0"), "0");
        assertThat(sum(d, true)).isEqualByComparingTo(sum(d, false));
        assertThat(net(d, ASSET_ACCT)).isEqualByComparingTo("-800");
        assertThat(net(d, GAIN_LOSS)).isEqualByComparingTo("500");
    }

    @Test
    void capitalisation_manual_creditsClearing() {
        poster.postCapitalisation(asset("1000", "1000", "0", "0"), category,
                LocalDate.of(2026, 1, 1), "TZS", 1L);
        ArgumentCaptor<JournalEntryDraft> c = ArgumentCaptor.forClass(JournalEntryDraft.class);
        verify(posting).post(c.capture());
        assertThat(net(c.getValue(), CLEARING)).isEqualByComparingTo("-1000");
        assertThat(net(c.getValue(), ASSET_ACCT)).isEqualByComparingTo("1000");
    }

    @Test
    void capitalisation_fromBill_defaultCreditsPurchases_notClearing() {
        poster.postCapitalisation(asset("1000", "1000", "0", "0"), category,
                LocalDate.of(2026, 1, 1), "TZS", 1L, true, null);
        ArgumentCaptor<JournalEntryDraft> c = ArgumentCaptor.forClass(JournalEntryDraft.class);
        verify(posting).post(c.capture());
        assertThat(net(c.getValue(), PURCHASES)).isEqualByComparingTo("-1000");
        assertThat(c.getValue().lines()).extracting(LineDraft::accountId).doesNotContain(CLEARING);
    }

    @Test
    void capitalisation_fromBill_creditsTheLinesOwnAccount() {
        poster.postCapitalisation(asset("1000", "1000", "0", "0"), category,
                LocalDate.of(2026, 1, 1), "TZS", 1L, true, 77L);
        ArgumentCaptor<JournalEntryDraft> c = ArgumentCaptor.forClass(JournalEntryDraft.class);
        verify(posting).post(c.capture());
        assertThat(net(c.getValue(), 77L)).isEqualByComparingTo("-1000");
    }
}
