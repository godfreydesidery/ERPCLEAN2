package com.erp.platform.events;

import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class StuckDomainEventServiceImpl implements StuckDomainEventService {

    static final int MAX_PAGE_SIZE = 100;
    /** audit_logs.target_type of a replayed outbox event. */
    static final String AUDIT_TARGET = "domain_events";

    private final DomainEventRepository events;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;

    public StuckDomainEventServiceImpl(DomainEventRepository events, ScopeGuard scopeGuard,
                                       AuditService audit) {
        this.events     = events;
        this.scopeGuard = scopeGuard;
        this.audit      = audit;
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

    /**
     * Requeues one FAILED event (INT-G01). The row is locked first, so a double click serialises
     * and the second click is refused as "already queued". The dispatcher's own idempotency
     * guards make the redelivery safe: a handler that already applied its effect skips it.
     */
    @Override
    @Transactional
    public StuckDomainEventDto replay(Long companyId, String eventUid) {
        RequestContext.Principal caller = RequestContext.get();
        scopeGuard.assertCanActIn(caller, companyId);
        if (eventUid == null || eventUid.isBlank()) {
            throw new NotFoundException("Background update not found.");
        }
        DomainEvent event = events.lockByCompanyIdAndUid(companyId, eventUid)
                .orElseThrow(() -> new NotFoundException("Background update not found."));
        if (event.getStatus() != DomainEventStatus.FAILED) {
            throw new ConflictException(event.getStatus() == DomainEventStatus.DISPATCHED
                    ? "This background update has already been delivered; there is nothing to retry."
                    : "This background update is already queued and is being retried.");
        }

        int previousAttempts = event.getAttemptCount();
        event.requeue();
        events.save(event);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("eventType", event.getEventType());
        detail.put("aggregateType", event.getAggregateType());
        detail.put("aggregateUid", event.getAggregateUid());
        detail.put("previousAttemptCount", previousAttempts);
        detail.put("replayedBy", caller != null ? caller.username() : null);
        audit.recordInScope(
                AuditEvent.of(AuditActions.OUTBOX_EVENT_REPLAYED, AUDIT_TARGET, event.getId(),
                        event.getUid()).detail(detail),
                event.getCompanyId(), event.getBranchId());
        return toDto(event);
    }

    static StuckDomainEventDto toDto(DomainEvent e) {
        return new StuckDomainEventDto(e.getUid(), e.getEventType(), e.getAggregateType(),
                e.getAggregateUid(), e.getStatus(), e.getAttemptCount(), e.getOccurredAt());
    }
}
