package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.gl.domain.dto.GlPostingFailure;
import com.erp.modules.gl.domain.dto.GlPostingRetry;
import com.erp.modules.gl.domain.enums.GlPostingFailureKind;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.gl.service.GlPostingFailureRecorder;
import com.erp.modules.stock.service.InventoryGlPoster.CogsLeg;
import com.erp.modules.stock.service.InventoryGlPoster.UncostedLeg;
import com.erp.platform.common.api.ConflictException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** G-11: a sale of uncosted stock is listed as an UNCOSTED_ISSUE posting exception and can be re-posted. */
class UncostedIssueFlagTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 23);
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void flag_recordsASaleCogsException_namingDocumentAndProduct() {
        GlPostingFailureRecorder recorder = mock(GlPostingFailureRecorder.class);
        InventoryGlPoster poster = new InventoryGlPoster(
                mock(GLPostingService.class), mock(GLConfigResolver.class), recorder);

        poster.flagUncostedIssue(1L, 10L, DAY, "INVUID", "INV-0458", "TZS",
                List.of(new UncostedLeg(7L, "PROD-0852", new BigDecimal("3"))));

        ArgumentCaptor<GlPostingFailure> failure = ArgumentCaptor.forClass(GlPostingFailure.class);
        ArgumentCaptor<Throwable> cause = ArgumentCaptor.forClass(Throwable.class);
        verify(recorder).record(failure.capture(), cause.capture());
        assertThat(failure.getValue().kind()).isEqualTo(GlPostingFailureKind.UNCOSTED_ISSUE);
        assertThat(failure.getValue().sourceType()).isEqualTo(JournalSourceType.COGS);
        assertThat(failure.getValue().sourceRef()).isEqualTo("INVUID");
        assertThat(failure.getValue().documentNumber()).isEqualTo("INV-0458");
        assertThat(cause.getValue()).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PROD-0852").hasMessageContaining("INV-0458");
    }

    @Test
    void flag_withNothingUncosted_recordsNothing() {
        GlPostingFailureRecorder recorder = mock(GlPostingFailureRecorder.class);
        InventoryGlPoster poster = new InventoryGlPoster(
                mock(GLPostingService.class), mock(GLConfigResolver.class), recorder);

        poster.flagUncostedIssue(1L, 10L, DAY, "INVUID", "INV-1", "TZS", List.of());

        verify(recorder, never()).record(any(), any());
    }

    @Test
    void repost_whileProductStillHasNoCost_isRefusedNamingTheProduct() {
        InventoryGlPoster poster = mock(InventoryGlPoster.class);
        InventoryValuationService valuation = mock(InventoryValuationService.class);
        when(valuation.currentAvgCost(1L, 7L)).thenReturn(null);
        InventoryGlRetryHandler handler = new InventoryGlRetryHandler(poster, mapper, valuation);

        assertThatThrownBy(() -> handler.repost(retry()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("PROD-0852");
        verify(poster, never()).postCogsInNewTx(any(), any(), any(), any(), any(), any(), anyList());
    }

    @Test
    void repost_onceCostExists_postsCogsThenLowersStockValue() {
        InventoryGlPoster poster = mock(InventoryGlPoster.class);
        InventoryValuationService valuation = mock(InventoryValuationService.class);
        when(valuation.currentAvgCost(1L, 7L)).thenReturn(new BigDecimal("300"));
        when(poster.postCogsInNewTx(eq(1L), eq(10L), eq(DAY), eq("INVUID"), eq("INV-0458"),
                eq("TZS"), anyList())).thenReturn("JEUID");
        InventoryGlRetryHandler handler = new InventoryGlRetryHandler(poster, mapper, valuation);

        assertThat(handler.repost(retry())).isEqualTo("JEUID");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<CogsLeg>> legs = ArgumentCaptor.forClass(List.class);
        verify(poster).postCogsInNewTx(eq(1L), eq(10L), eq(DAY), eq("INVUID"), eq("INV-0458"),
                eq("TZS"), legs.capture());
        assertThat(legs.getValue()).hasSize(1);
        assertThat(legs.getValue().get(0).value()).isEqualByComparingTo("900");
        verify(valuation).costIssue(1L, 10L, 7L, new BigDecimal("3"));
    }

    @Test
    void repost_whenTheGlPostIsSwallowed_changesNoStockValue() {
        InventoryGlPoster poster = mock(InventoryGlPoster.class);
        InventoryValuationService valuation = mock(InventoryValuationService.class);
        when(valuation.currentAvgCost(1L, 7L)).thenReturn(new BigDecimal("300"));
        when(poster.postCogsInNewTx(any(), any(), any(), any(), any(), any(), anyList()))
                .thenReturn(null);
        InventoryGlRetryHandler handler = new InventoryGlRetryHandler(poster, mapper, valuation);

        assertThat(handler.repost(retry())).isNull();
        verify(valuation, never()).costIssue(any(), any(), any(), any());
    }

    private GlPostingRetry retry() {
        Map<String, Object> args = Map.of(
                "currency", "TZS",
                "legs", List.of(),
                "uncosted", List.of(Map.of("productId", 7, "productCode", "PROD-0852", "qty", 3)));
        JsonNode node = mapper.valueToTree(args);
        return new GlPostingRetry(GlPostingFailureKind.UNCOSTED_ISSUE, 1L, 10L,
                JournalSourceType.COGS, "INVUID", "INV-0458", DAY, node);
    }
}
