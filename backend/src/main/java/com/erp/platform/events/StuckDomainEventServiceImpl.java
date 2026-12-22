package com.erp.platform.events;

import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class StuckDomainEventServiceImpl implements StuckDomainEventService {

    static final int MAX_PAGE_SIZE = 100;

    private final DomainEventRepository events;
    private final ScopeGuard scopeGuard;

    public StuckDomainEventServiceImpl(DomainEventRepository events, ScopeGuard scopeGuard) {
        this.events     = events;
        this.scopeGuard = scopeGuard;
    }

    @Override
    public Page<StuckDomainEventDto> list(Long companyId, boolean includeRetrying, int page,
                                          int size) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        // Unsorted on purpose: the query fixes the order (newest first), so a caller-supplied sort
        // can never name a column of this platform table.
        return events.findNeedingAttentionByCompanyId(companyId, includeRetrying,
                        PageRequest.of(Math.max(page, 0), safeSize))
                .map(StuckDomainEventServiceImpl::toDto);
    }

    @Override
    public StuckDomainEventSummaryDto summary(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return new StuckDomainEventSummaryDto(
                events.countByCompanyIdAndStatus(companyId, DomainEventStatus.FAILED),
                events.countByCompanyIdAndStatusAndAttemptCountGreaterThan(
                        companyId, DomainEventStatus.PENDING, 0));
    }

    static StuckDomainEventDto toDto(DomainEvent e) {
        return new StuckDomainEventDto(e.getUid(), e.getEventType(), e.getAggregateType(),
                e.getAggregateUid(), e.getStatus(), e.getAttemptCount(), e.getOccurredAt());
    }
}
