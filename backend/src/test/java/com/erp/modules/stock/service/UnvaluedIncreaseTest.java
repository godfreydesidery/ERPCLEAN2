package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.gl.domain.dto.GlPostingFailure;
import com.erp.modules.gl.domain.dto.GlPostingRetry;
import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.enums.GlPostingFailureKind;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.gl.service.GlPostingFailureRecorder;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** G-11 / INT-G20: stock increases that carry no value are listed, and can be valued later. */
class UnvaluedIncreaseTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 23);

    private final StockOnHandRepository onHands = mock(StockOnHandRepository.class);
    private final InventoryGlPoster glPoster = mock(InventoryGlPoster.class);
    private final InventoryValuationServiceImpl valuation = new InventoryValuationServiceImpl(
            onHands, glPoster, mock(LocationResolver.class), mock(ScopeGuard.class),
            mock(AuditService.class),
            mock(com.erp.modules.stock.repository.StockMovementRepository.class));

    @BeforeEach
    void principal() {
        RequestContext.set(RequestContext.Principal.system(1L, 10L));
    }

    @AfterEach
    void clear() {
        RequestContext.clear();
    }

    @Test
    void poster_flagsAnOpeningBalanceAsUnvaluedIncrease_keyedOnTheOnHandRow() {
        GlPostingFailureRecorder recorder = mock(GlPostingFailureRecorder.class);
        InventoryGlPoster poster = new InventoryGlPoster(
                mock(GLPostingService.class), mock(GLConfigResolver.class), recorder);

        poster.flagUnvaluedIncrease(1L, 10L, DAY, true, "SOH1", "MOV1", 7L, "PROD-1",
                new BigDecimal("12"), "TZS");

        ArgumentCaptor<GlPostingFailure> f = ArgumentCaptor.forClass(GlPostingFailure.class);
        ArgumentCaptor<Throwable> cause = ArgumentCaptor.forClass(Throwable.class);
        verify(recorder).record(f.capture(), cause.capture());
        assertThat(f.getValue().kind()).isEqualTo(GlPostingFailureKind.UNVALUED_INCREASE);
        assertThat(f.getValue().sourceType()).isEqualTo(JournalSourceType.OPENING_INVENTORY);
        assertThat(f.getValue().sourceRef()).isEqualTo("SOH1");
        assertThat(cause.getValue()).hasMessageContaining("PROD-1").hasMessageContaining("12");
    }

    @Test
    void poster_flagsAnAdjustmentKeyedOnTheMovement() {
        GlPostingFailureRecorder recorder = mock(GlPostingFailureRecorder.class);
        InventoryGlPoster poster = new InventoryGlPoster(
                mock(GLPostingService.class), mock(GLConfigResolver.class), recorder);

        poster.flagUnvaluedIncrease(1L, 10L, DAY, false, "SOH1", "MOV1", 7L, "PROD-1",
                new BigDecimal("2"), "TZS");

        ArgumentCaptor<GlPostingFailure> f = ArgumentCaptor.forClass(GlPostingFailure.class);
        verify(recorder).record(f.capture(), any());
        assertThat(f.getValue().sourceType()).isEqualTo(JournalSourceType.STOCK_ADJUSTMENT);
        assertThat(f.getValue().sourceRef()).isEqualTo("MOV1");
    }

    @Test
    void poster_ignoresZeroQuantity() {
        GlPostingFailureRecorder recorder = mock(GlPostingFailureRecorder.class);
        InventoryGlPoster poster = new InventoryGlPoster(
                mock(GLPostingService.class), mock(GLConfigResolver.class), recorder);
        poster.flagUnvaluedIncrease(1L, 10L, DAY, false, "S", "M", 7L, "P", BigDecimal.ZERO, "TZS");
        verify(recorder, never()).record(any(), any());
    }

    @Test
    void adjustmentIncrease_withNoAverageCost_isFlagged() {
        StockOnHand soh = row("5");
        valuation.revalueAdjustment("MOV1", soh, new BigDecimal("5"), DAY, null, null, "PROD-1",
                "COUNT");

        verify(glPoster).flagUnvaluedIncrease(eq(1L), eq(10L), eq(DAY), eq(false), any(),
                eq("MOV1"), eq(7L), eq("PROD-1"), eq(new BigDecimal("5")), eq("TZS"));
    }

    @Test
    void adjustmentDecrease_withNoAverageCost_isNotFlagged() {
        valuation.revalueAdjustment("MOV1", row("5"), new BigDecimal("-2"), DAY, null, null,
                "PROD-1", "COUNT");
        verify(glPoster, never()).flagUnvaluedIncrease(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(),
                any(), any(), any(), any(), any(), any());
    }

    @Test
    void value_refusedWhileTheProductStillHasNoCost() {
        StockOnHand soh = row("5");
        when(onHands.findByUid("SOH1")).thenReturn(Optional.of(soh));
        when(onHands.findByCompanyIdAndProductId(1L, 7L)).thenReturn(List.of(soh));

        assertThatThrownBy(() -> valuation.valueUnvaluedIncrease(1L, "SOH1",
                new BigDecimal("5"), false, "MOV1", DAY, "PROD-1"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("PROD-1");
    }

    @Test
    void value_onceCosted_addsValueAndPostsInventoryDebit() {
        StockOnHand soh = row("5");
        StockOnHand costed = row("1");
        costed.applyCostRecompute(new BigDecimal("300"), new BigDecimal("300"), null);
        when(onHands.findByUid("SOH1")).thenReturn(Optional.of(soh));
        when(onHands.findByCompanyIdAndProductId(1L, 7L)).thenReturn(List.of(costed));
        JournalEntryDto je = mock(JournalEntryDto.class);
        when(je.uid()).thenReturn("JE1");
        when(glPoster.postAdjustmentDirect(eq(1L), eq(10L), eq(DAY), any())).thenReturn(je);

        String uid = valuation.valueUnvaluedIncrease(1L, "SOH1", new BigDecimal("5"), false,
                "MOV1", DAY, "PROD-1");

        assertThat(uid).isEqualTo("JE1");
        assertThat(soh.getOnHandValue()).isEqualByComparingTo("1500");
        assertThat(soh.getAvgCost()).isEqualByComparingTo("300");
        ArgumentCaptor<InventoryGlPoster.AdjustmentPostCmd> cmd =
                ArgumentCaptor.forClass(InventoryGlPoster.AdjustmentPostCmd.class);
        verify(glPoster).postAdjustmentDirect(eq(1L), eq(10L), eq(DAY), cmd.capture());
        assertThat(cmd.getValue().decrease()).isFalse();
        assertThat(cmd.getValue().value()).isEqualByComparingTo("1500");
    }

    @Test
    void value_anotherCompanysRow_isNotFound() {
        when(onHands.findByUid("SOH1")).thenReturn(Optional.of(row("5")));
        assertThatThrownBy(() -> valuation.valueUnvaluedIncrease(2L, "SOH1",
                new BigDecimal("5"), false, "MOV1", DAY, "PROD-1"))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void handler_routesTheNewKindToTheValuationService() {
        InventoryValuationService v = mock(InventoryValuationService.class);
        when(v.valueUnvaluedIncrease(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(),
                any(), any(), any())).thenReturn("JE9");
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        InventoryGlRetryHandler handler =
                new InventoryGlRetryHandler(mock(InventoryGlPoster.class), mapper, v);
        var args = mapper.valueToTree(Map.of("stockOnHandUid", "SOH1", "movementUid", "MOV1",
                "productCode", "PROD-1", "qty", 5, "opening", true, "currency", "TZS"));

        String uid = handler.repost(new GlPostingRetry(GlPostingFailureKind.UNVALUED_INCREASE,
                1L, 10L, JournalSourceType.OPENING_INVENTORY, "SOH1", "PROD-1", DAY, args));

        assertThat(uid).isEqualTo("JE9");
        verify(v).valueUnvaluedIncrease(1L, "SOH1", new BigDecimal("5"), true, "MOV1", DAY,
                "PROD-1");
    }

    private static StockOnHand row(String qty) {
        StockOnHand r = new StockOnHand(1L, 10L, 99L, 7L);
        r.applyDelta(new BigDecimal(qty), null);
        try {
            var f = StockOnHand.class.getDeclaredField("uid");
            f.setAccessible(true);
            f.set(r, "SOH1");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return r;
    }
}
