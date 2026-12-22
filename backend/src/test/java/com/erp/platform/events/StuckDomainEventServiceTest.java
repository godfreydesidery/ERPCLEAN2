package com.erp.platform.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.erp.platform.security.ScopeGuard;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;

/** INT-G01: the read-only failed-events view — scoped, size-capped, no error text exposed. */
class StuckDomainEventServiceTest {

    private final DomainEventRepository repo = mock(DomainEventRepository.class);
    private final ScopeGuard scope = mock(ScopeGuard.class);
    private final StuckDomainEventServiceImpl service = new StuckDomainEventServiceImpl(repo, scope);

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
}
