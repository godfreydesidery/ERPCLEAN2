package com.erp.platform.events;

import org.springframework.data.domain.Page;

/**
 * Read-only view of a company's outbox events that need attention (INT-G01). Lists and counts
 * only — no replay, no status change. Scoped to a company the caller may act in.
 */
public interface StuckDomainEventService {

    /** FAILED events, plus retrying PENDING ones when {@code includeRetrying}; newest first. */
    Page<StuckDomainEventDto> list(Long companyId, boolean includeRetrying, int page, int size);

    /** Counts of FAILED and retrying events for the company. */
    StuckDomainEventSummaryDto summary(Long companyId);
}
