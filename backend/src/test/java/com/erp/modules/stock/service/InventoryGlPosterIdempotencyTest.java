package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.gl.service.GlPostingFailureRecorder;
import com.erp.modules.stock.service.InventoryGlPoster.CogsLeg;
import com.erp.modules.stock.service.InventoryGlPoster.ReceiptLeg;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The REQUIRES_NEW inventory posters are idempotent by source: when a live journal for the same
 * (company, source type, source ref) exists the poster returns its uid, posts nothing and records no
 * posting exception. The two REVERSAL posters post under the ORIGINAL document's source key, so they
 * must not be short-circuited by the original journal.
 */
class InventoryGlPosterIdempotencyTest {

    private GLPostingService gl;
    private GLConfigResolver resolver;
    private GlPostingFailureRecorder failures;
    private InventoryGlPoster poster;
    private JournalEntryDto existing;

    @BeforeEach
    void setUp() {
        gl = mock(GLPostingService.class);
        resolver = mock(GLConfigResolver.class);
        failures = mock(GlPostingFailureRecorder.class);
        poster = new InventoryGlPoster(gl, resolver, failures);
        existing = mock(JournalEntryDto.class);
        when(existing.uid()).thenReturn("je-existing");
    }

    @Test
    void receipt_liveJournalExists_returnsItsUid_postsNothing() {
        when(gl.findLiveEntry(1L, JournalSourceType.STOCK_RECEIPT, "grn-1"))
                .thenReturn(Optional.of(existing));

        String uid = poster.postReceiptInNewTx(1L, 2L, LocalDate.now(), "grn-1", "GRN-1", "TZS",
                List.of(new ReceiptLeg("l1", "P1", new BigDecimal("10"))));

        assertThat(uid).isEqualTo("je-existing");
        verify(gl, never()).post(any(JournalEntryDraft.class));
        verifyNoInteractions(resolver, failures);
    }

    @Test
    void cogs_liveJournalExists_returnsItsUid_postsNothing() {
        when(gl.findLiveEntry(1L, JournalSourceType.COGS, "inv-1"))
                .thenReturn(Optional.of(existing));

        String uid = poster.postCogsInNewTx(1L, 2L, LocalDate.now(), "inv-1", "INV-1", "TZS",
                List.of(new CogsLeg(5L, "P1", new BigDecimal("10"))));

        assertThat(uid).isEqualTo("je-existing");
        verify(gl, never()).post(any(JournalEntryDraft.class));
        verifyNoInteractions(failures);
    }

    @Test
    void landedCostAndPurchaseReturn_liveJournalExists_postNothing() {
        when(gl.findLiveEntry(1L, JournalSourceType.LANDED_COST, "lc-1"))
                .thenReturn(Optional.of(existing));
        when(gl.findLiveEntry(1L, JournalSourceType.PURCHASE_RETURN, "pr-1"))
                .thenReturn(Optional.of(existing));

        assertThat(poster.postLandedCostInNewTx(1L, 2L, LocalDate.now(), "lc-1", "LC-1", "TZS",
                new BigDecimal("5"))).isEqualTo("je-existing");
        verify(gl, never()).post(any(JournalEntryDraft.class));
        verifyNoInteractions(failures);
    }

    @Test
    void receiptReversal_isNotShortCircuitedByTheOriginalReceiptJournal() {
        when(gl.findLiveEntry(any(), any(), any())).thenReturn(Optional.of(existing));
        JournalEntryDto reversal = mock(JournalEntryDto.class);
        when(reversal.uid()).thenReturn("je-reversal");
        when(gl.post(any(JournalEntryDraft.class))).thenReturn(reversal);
        when(resolver.resolve(any(), any(com.erp.modules.gl.domain.enums.GlConfigKey.class)))
                .thenAnswer(inv -> {
                    var coa = mock(com.erp.modules.gl.domain.entity.ChartOfAccount.class);
                    when(coa.getId()).thenReturn(100L);
                    return coa;
                });

        String uid = poster.postReceiptReversalInNewTx(1L, 2L, LocalDate.now(), "grn-1",
                "GRN-1", "TZS", new BigDecimal("10"));

        assertThat(uid).isEqualTo("je-reversal");
    }
}
