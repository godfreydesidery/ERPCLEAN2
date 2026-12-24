package com.erp.modules.gl.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.erp.modules.gl.domain.dto.GlPostingFailure;
import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.platform.common.money.FxDocumentConverter;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The REQUIRES_NEW sale posters are idempotent by source: a live journal for the same (company,
 * source type, source ref) is returned as the result, nothing is posted and no posting exception is
 * recorded (Wave 0 integration defect: dispatch retry after a sibling handler's failure).
 */
class GLPostingSafeInvokerIdempotencyTest {

    private GLPostingService postingService;
    private GLConfigResolver configResolver;
    private GlPostingFailureRecorder failures;
    private GLPostingSafeInvoker invoker;
    private JournalEntryDto existing;

    @BeforeEach
    void setUp() {
        postingService = mock(GLPostingService.class);
        configResolver = mock(GLConfigResolver.class);
        failures = mock(GlPostingFailureRecorder.class);
        existing = mock(JournalEntryDto.class);
        when(existing.uid()).thenReturn("je-existing");
        invoker = new GLPostingSafeInvoker(postingService, configResolver,
                mock(FxDocumentConverter.class), mock(CompanyRepository.class), null, failures);
    }

    @Test
    void postSaleWithTenders_liveJournalExists_returnsItAndPostsNothing() {
        when(postingService.findLiveEntry(1L, JournalSourceType.SALES, "inv-1"))
                .thenReturn(Optional.of(existing));

        JournalEntryDto result = invoker.postSaleWithTendersInNewTx(1L, 2L, "inv-1", "TZS",
                new BigDecimal("118"), new BigDecimal("100"), new BigDecimal("18"), true,
                List.of(), LocalDate.now(), null, null, null, null);

        assertThat(result).isSameAs(existing);
        verify(postingService, never()).post(any(JournalEntryDraft.class));
        verifyNoInteractions(configResolver, failures);
    }

    @Test
    void postSaleInNewTx_liveJournalExists_returnsItAndPostsNothing() {
        when(postingService.findLiveEntry(1L, JournalSourceType.SALES, "inv-1"))
                .thenReturn(Optional.of(existing));

        JournalEntryDto result = invoker.postSaleInNewTx(1L, 2L, "inv-1", "TZS",
                new BigDecimal("118"), new BigDecimal("100"), new BigDecimal("18"), true,
                LocalDate.now(), null, null, null, null);

        assertThat(result).isSameAs(existing);
        verify(postingService, never()).post(any(JournalEntryDraft.class));
        verifyNoInteractions(failures);
    }

    @Test
    void postSaleReturn_liveReturnJournalExists_returnsItAndPostsNothing() {
        when(postingService.findLiveEntry(1L, JournalSourceType.SALES_REVERSAL, "ret-1"))
                .thenReturn(Optional.of(existing));

        JournalEntryDto result = invoker.postSaleReturnInNewTx(1L, 2L, "ret-1", "RET-1", "TZS",
                new BigDecimal("118"), new BigDecimal("100"), new BigDecimal("18"),
                LocalDate.now(), null, null, null, null);

        assertThat(result).isSameAs(existing);
        verify(postingService, never()).post(any(JournalEntryDraft.class));
        verifyNoInteractions(failures);
    }

    @Test
    void postSaleWithTenders_noLiveJournal_stillAttemptsPostAndRecordsRealFailure() {
        when(postingService.findLiveEntry(any(), any(), any())).thenReturn(Optional.empty());
        // companies mock returns null Optional -> the attempt fails; that failure must be recorded.

        JournalEntryDto result = invoker.postSaleWithTendersInNewTx(1L, 2L, "inv-2", "TZS",
                new BigDecimal("118"), new BigDecimal("100"), new BigDecimal("18"), true,
                List.of(), LocalDate.now(), null, null, null, null);

        assertThat(result).isNull();
        verify(failures).record(any(GlPostingFailure.class), any());
    }
}
