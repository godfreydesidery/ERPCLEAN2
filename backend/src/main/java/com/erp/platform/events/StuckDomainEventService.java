package com.erp.platform.events;

import org.springframework.data.domain.Page;

/**
 * A company's outbox events that need attention (INT-G01): list and count them, and put a parked
 * FAILED one back in the queue. Scoped to a company the caller may act in.
 */
public interface StuckDomainEventService {

    /** FAILED events, plus retrying PENDING ones when {@code includeRetrying}; newest first. */
    Page<StuckDomainEventDto> list(Long companyId, boolean includeRetrying, int page, int size);

    /** Counts of FAILED and retrying events for the company. */
    StuckDomainEventSummaryDto summary(Long companyId);

    /**
     * Puts one FAILED event of the company back in the queue so the dispatcher delivers it again
     * with a fresh retry budget. Audited. Only a FAILED event can be replayed; any other status is
     * a conflict. An event of another company is not found.
     *
     * @return the event as it now stands (PENDING, no attempts yet)
     */
    StuckDomainEventDto replay(Long companyId, String eventUid);
}
