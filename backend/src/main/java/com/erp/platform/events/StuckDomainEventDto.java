package com.erp.platform.events;

import java.time.Instant;

/**
 * A cross-module event that could not be delivered (INT-G01): parked {@code FAILED} after the
 * retry cap, or still {@code PENDING} after one or more failed attempts.
 *
 * <p>The stored failure text ({@code last_error}) is deliberately NOT exposed: it is a raw
 * exception message and may carry internal detail. Support reads it from the server log, where
 * the dispatcher logs it with the event uid.
 */
public record StuckDomainEventDto(
        String uid,
        String eventType,
        String aggregateType,
        String aggregateUid,
        DomainEventStatus status,
        int attemptCount,
        Instant occurredAt
) {}
