package com.erp.platform.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.ScopeGuard;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;

/**
 * INT-G01: the failed-events view — scoped, size-capped, no error text exposed — and the replay of
 * a FAILED event (requeued with a fresh retry budget, audited, anything else refused).
 */
class StuckDomainEventServiceTest {

    private final DomainEventRepository repo = mock(DomainEventRepository.class);
    private final ScopeGuard scope = mock(ScopeGuard.class);
    private final AuditService audit = mock(AuditService.class);
    private final StuckDomainEventServiceImpl service =
            new StuckDomainEventServiceImpl(repo, scope, audit);

    private static DomainEvent failedEvent() {
        DomainEvent e = new DomainEvent("SALE.POSTED", "SALES_INVOICE", 7L, "01HAGG", 1L, 2L, "{}");
        for (int i = 0; i < 5; i++) {
            e.recordFailure("org.postgresql.util.PSQLException: secret detail", 5);
        }
        return e;
    }

    @Test
    void listsTheCompanysEventsWithoutTheStoredErrorText() {
        when(repo.findNeedingAttentionByCompanyId(eq(1L), eq(false), any()))
                .thenAnswer(inv -> new PageImpl<>(List.of(failedEvent()), inv.getArgument(2), 1));

        var page = service.list(1L, false, 0, 20);

        assertThat(page.getContent()).hasSize(1);
        StuckDomainEventDto dto = page.getContent().get(0);
        assertThat(dto.status()).isEqualTo(DomainEventStatus.FAILED);
        assertThat(dto.attemptCount()).isEqualTo(5);
        assertThat(dto.eventType()).isEqualTo("SALE.POSTED");
        assertThat(dto.toString()).doesNotContain("PSQLException").doesNotContain("secret");
        verify(scope).assertCanActIn(any(), eq(1L));
    }

    @Test
    void capsThePageSize() {
        when(repo.findNeedingAttentionByCompanyId(eq(1L), eq(true), any()))
                .thenAnswer(inv -> new PageImpl<>(List.of(), inv.getArgument(2), 0));

        service.list(1L, true, -3, 5_000);

        ArgumentCaptor<Pageable> p = ArgumentCaptor.forClass(Pageable.class);
        verify(repo).findNeedingAttentionByCompanyId(eq(1L), eq(true), p.capture());
        assertThat(p.getValue().getPageSize()).isEqualTo(StuckDomainEventServiceImpl.MAX_PAGE_SIZE);
        assertThat(p.getValue().getPageNumber()).isZero();
    }

    @Test
    void summaryCountsFailedAndRetrying() {
        when(repo.countByCompanyIdAndStatus(1L, DomainEventStatus.FAILED)).thenReturn(3L);
        when(repo.countByCompanyIdAndStatusAndAttemptCountGreaterThan(
                1L, DomainEventStatus.PENDING, 0)).thenReturn(2L);

        assertThat(service.summary(1L)).isEqualTo(new StuckDomainEventSummaryDto(3, 2));
    }

    @Test
    void anotherCompanyIsRefusedBeforeAnyRead() {
        doThrow(new AccessDeniedException("no")).when(scope).assertCanActIn(any(), eq(9L));

        assertThatThrownBy(() -> service.summary(9L)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.list(9L, false, 0, 20))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(repo);
    }

    @Test
    void replayRequeuesAFailedEventWithAFreshBudgetAndAuditsIt() {
        DomainEvent failed = failedEvent();
        when(repo.lockByCompanyIdAndUid(1L, "01HEVT")).thenReturn(Optional.of(failed));

        StuckDomainEventDto dto = service.replay(1L, "01HEVT");

        assertThat(dto.status()).isEqualTo(DomainEventStatus.PENDING);
        assertThat(dto.attemptCount()).isZero();
        assertThat(failed.getStatus()).isEqualTo(DomainEventStatus.PENDING);
        assertThat(failed.getAttemptCount()).isZero();
        verify(repo).save(failed);
        ArgumentCaptor<AuditEvent> ev = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).recordInScope(ev.capture(), eq(1L), eq(2L));
        assertThat(ev.getValue().action()).isEqualTo(AuditActions.OUTBOX_EVENT_REPLAYED);
        assertThat(ev.getValue().detail()).containsEntry("previousAttemptCount", 5)
                .containsEntry("eventType", "SALE.POSTED");
        verify(scope).assertCanActIn(any(), eq(1L));
    }

    @Test
    void replayRefusesAnEventThatIsNotFailed() {
        DomainEvent pending = new DomainEvent("SALE.POSTED", "SALES_INVOICE", 7L, "01HAGG", 1L, 2L, "{}");
        DomainEvent delivered = new DomainEvent("SALE.POSTED", "SALES_INVOICE", 8L, "01HAGH", 1L, 2L, "{}");
        delivered.markDispatched(Instant.now());
        when(repo.lockByCompanyIdAndUid(1L, "PENDING1")).thenReturn(Optional.of(pending));
        when(repo.lockByCompanyIdAndUid(1L, "DONE1")).thenReturn(Optional.of(delivered));

        assertThatThrownBy(() -> service.replay(1L, "PENDING1"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already queued");
        assertThatThrownBy(() -> service.replay(1L, "DONE1"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already been delivered");
        verify(repo, never()).save(any());
        verifyNoInteractions(audit);
    }

    @Test
    void replayOfAnUnknownOrForeignEventIsNotFound() {
        when(repo.lockByCompanyIdAndUid(1L, "NOPE")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.replay(1L, "NOPE")).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.replay(1L, " ")).isInstanceOf(NotFoundException.class);
        verifyNoInteractions(audit);
    }

    @Test
    void replayInAnotherCompanyIsRefusedBeforeAnyRead() {
        doThrow(new AccessDeniedException("no")).when(scope).assertCanActIn(any(), eq(9L));

        assertThatThrownBy(() -> service.replay(9L, "01HEVT"))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(repo, audit);
    }
}
