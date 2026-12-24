package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.gl.service.GlPostingExceptionDismissalService;
import com.erp.modules.sales.domain.dto.PosCashMovedPayload;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.time.BusinessZone;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** G-15: voiding a late offline sale reverses its cash reclass (a new posting). */
class LateOfflineSaleVoidReversalTest {

    private static final Instant CLOSED = Instant.parse("2026-12-20T18:00:00Z");

    private final PosSessionRepository sessions = mock(PosSessionRepository.class);
    private final GLPostingService glPosting = mock(GLPostingService.class);
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final AuditService audit = mock(AuditService.class);
    private final GlPostingExceptionDismissalService dismissal =
            mock(GlPostingExceptionDismissalService.class);
    private final CompanyCalendar calendar = CompanyCalendar.fixed(BusinessZone.DEFAULT,
            Clock.fixed(Instant.parse("2026-12-23T10:00:00Z"), java.time.ZoneOffset.UTC));
    private final LateOfflineSaleVoidReversal reversal =
            new LateOfflineSaleVoidReversal(sessions, glPosting, calendar, outbox, audit, dismissal);

    private final PosSession session = mock(PosSession.class);

    private SalesInvoice invoice(Instant syncedAt) {
        SalesInvoice inv = mock(SalesInvoice.class);
        when(inv.getCompanyId()).thenReturn(1L);
        when(inv.getPosSessionId()).thenReturn(5L);
        when(inv.getSyncedAt()).thenReturn(syncedAt);
        when(inv.getUid()).thenReturn("INVUID");
        when(inv.getId()).thenReturn(9L);
        when(inv.getInvoiceNumber()).thenReturn("INV-9");
        when(session.getId()).thenReturn(5L);
        when(session.getUid()).thenReturn("SESUID");
        when(session.getBranchId()).thenReturn(2L);
        when(session.getSessionNumber()).thenReturn("POS-1");
        when(session.getClosedAt()).thenReturn(CLOSED);
        when(sessions.findByCompanyIdAndId(1L, 5L)).thenReturn(Optional.of(session));
        return inv;
    }

    private JournalEntryDto journal(String uid) {
        JournalEntryDto j = mock(JournalEntryDto.class);
        when(j.uid()).thenReturn(uid);
        return j;
    }

    @Test
    void lateSale_reversesTheReclass_dated_today_publishesAndAudits() {
        SalesInvoice inv = invoice(CLOSED.plusSeconds(3600));
        JournalEntryDto reclass = journal("RECLASS1");
        JournalEntryDto rev = journal("REV1");
        when(glPosting.findLiveEntry(1L, JournalSourceType.POS_VARIANCE, "INVUID"))
                .thenReturn(Optional.of(reclass));
        when(glPosting.postReversal(eq("RECLASS1"), eq(LocalDate.of(2026, 12, 23)),
                eq(JournalSourceType.POS_VARIANCE), eq("INVUID"), any(), any(String.class)))
                .thenReturn(rev);

        assertThat(reversal.reverseIfLate(inv)).isTrue();

        ArgumentCaptor<PosCashMovedPayload> payload = ArgumentCaptor.forClass(PosCashMovedPayload.class);
        verify(outbox).publish(eq(DomainEventType.POS_CASH_MOVED), any(), eq(5L), any(), eq(1L),
                eq(2L), payload.capture());
        assertThat(payload.getValue().kind()).isEqualTo(PosCashMovedPayload.KIND_VARIANCE_REVERSAL);
        assertThat(payload.getValue().sourceUid()).isEqualTo("INVUID");
        assertThat(payload.getValue().journalEntryUid()).isEqualTo("REV1");
        ArgumentCaptor<AuditEvent> ev = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(ev.capture());
    }

    @Test
    void saleThatReachedTheServerWhileTheShiftWasOpen_isLeftAlone() {
        SalesInvoice inv = invoice(CLOSED.minusSeconds(60));

        assertThat(reversal.reverseIfLate(inv)).isFalse();

        verify(glPosting, never()).postReversal(any(), any(), any(), any(), any(), any());
    }

    @Test
    void notAPosSale_isLeftAlone() {
        SalesInvoice inv = mock(SalesInvoice.class);
        when(inv.getPosSessionId()).thenReturn(null);

        assertThat(reversal.reverseIfLate(inv)).isFalse();
    }

    @Test
    void lateSaleWithNoLiveReclass_hasNothingToReverse() {
        SalesInvoice inv = invoice(CLOSED.plusSeconds(60));
        when(glPosting.findLiveEntry(anyLong(), any(), any())).thenReturn(Optional.empty());

        assertThat(reversal.reverseIfLate(inv)).isFalse();

        verify(outbox, never()).publish(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void lateSaleWithNoLiveReclass_closesAPendingReclassExceptionAsNotNeeded() {
        SalesInvoice inv = invoice(CLOSED.plusSeconds(60));
        when(glPosting.findLiveEntry(anyLong(), any(), any())).thenReturn(Optional.empty());

        reversal.reverseIfLate(inv);

        verify(dismissal).dismissOpenBySource(eq(1L), eq(JournalSourceType.POS_VARIANCE),
                eq("INVUID"), any(String.class));
    }

    @Test
    void lateSaleWithALiveReclass_dismissesNothing() {
        SalesInvoice inv = invoice(CLOSED.plusSeconds(60));
        JournalEntryDto reclass = journal("RECLASS1");
        JournalEntryDto rev = journal("REV1");
        when(glPosting.findLiveEntry(anyLong(), any(), any()))
                .thenReturn(Optional.of(reclass));
        when(glPosting.postReversal(any(), any(), any(), any(), any(), any(String.class)))
                .thenReturn(rev);

        reversal.reverseIfLate(inv);

        verify(dismissal, never()).dismissOpenBySource(any(), any(), any(), any());
    }

    @Test
    void aReversalTheLedgerRefuses_failsTheVoidWithAFriendlyMessage() {
        SalesInvoice inv = invoice(CLOSED.plusSeconds(60));
        JournalEntryDto reclass = journal("RECLASS1");
        when(glPosting.findLiveEntry(anyLong(), any(), any()))
                .thenReturn(Optional.of(reclass));
        when(glPosting.postReversal(any(), any(), any(), any(), any(), any(String.class)))
                .thenThrow(new IllegalStateException("period closed: SQL detail"));

        assertThatThrownBy(() -> reversal.reverseIfLate(inv))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("could not be voided")
                .hasMessageNotContaining("SQL");
    }
}
