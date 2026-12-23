package com.erp.platform.events;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * In-process {@code @Scheduled} poller that claims PENDING {@link DomainEvent} rows and dispatches
 * them to registered {@link DomainEventHandler} beans (ADR-0009 D-4).
 *
 * <p><strong>Delivery semantics:</strong> at-least-once. A crash between "handler succeeded" and
 * "row marked DISPATCHED" causes redelivery on the next poll; every handler must be idempotent
 * (ADR-0009 D-5/D-6; use {@link IdempotencyGuard}).
 *
 * <p><strong>Failure handling (D-4/D-8):</strong> a throwing handler increments
 * {@code attempt_count}; at {@code max-attempts} the row is parked {@code FAILED} and skipped by
 * future polls. A poison event never blocks events behind it (D-7).
 *
 * <p><strong>Two transactions per attempt (INT-G03):</strong> the handlers run in one
 * {@code REQUIRES_NEW} transaction ({@link #dispatchInOwnTx}) and a failure is recorded in a
 * SEPARATE one ({@link #recordFailureInOwnTx}). Every real handler is {@code MANDATORY}
 * transactional, and a {@code MANDATORY} participant that throws marks the shared transaction
 * rollback-only on its way out — so a failure recorded in the handlers' own transaction was rolled
 * back with them: {@code attempt_count} never grew, the event never reached {@code FAILED}, the
 * commit threw {@code UnexpectedRollbackException} out of the poller, and every event behind it in
 * the batch was abandoned, every second. Recording separately also catches a handler that
 * swallows such a failure and returns normally (its dispatch cannot commit either). A failed attempt
 * rolls back ALL of the event's handlers, so the event's effects stay all-or-nothing; the
 * idempotency guards make the retry safe.
 *
 * <p><strong>No-handler policy (D-4 flagged item — recommended default):</strong> if no handler is
 * registered for an event type the event is marked {@code DISPATCHED} immediately and logged at
 * DEBUG. This avoids piling up PENDING rows for event types whose consumers are absent in a partial
 * deployment; it surfaces a misconfiguration via the DEBUG log.
 *
 * <p><strong>Multi-instance safety (ADR-0009 D-4/D-scaling — built):</strong> the poller reads a
 * batch un-locked, then {@link #dispatchOne(Long)} re-claims each row with
 * {@link DomainEventRepository#claimPendingForUpdate(Long)} ({@code FOR UPDATE SKIP LOCKED}), so two
 * pollers on two containers never dispatch the same event — the second instance's claim skips a row
 * the first has locked. The {@code @Version} on {@link DomainEvent} is a belt-and-braces backstop.
 *
 * <p>{@code fixedDelay} ensures a slow batch never overlaps itself.
 */
@Component
public class DomainEventDispatcher {

    private static final Logger log = LoggerFactory.getLogger(DomainEventDispatcher.class);

    /** Default batch size per poll — bounded to avoid long-running transaction locks. */
    private static final int BATCH_SIZE = 100;

    private final DomainEventRepository repository;
    private final Map<String, List<DomainEventHandler>> handlersByType;
    /**
     * Self-reference (via provider to break the construction cycle) so {@link #poll()} invokes
     * {@link #dispatchOne(Long)} THROUGH the Spring proxy. A plain {@code this.dispatchOne(...)}
     * self-invocation bypasses the proxy, so its {@code @Transactional(REQUIRES_NEW)} never engages —
     * which left handlers' {@code MANDATORY} posting service with "no existing transaction" and the
     * whole sale→stock / receipt→stock loop silently failing at runtime (unit tests masked it by
     * calling dispatchOne directly on the proxy bean).
     */
    private final ObjectProvider<DomainEventDispatcher> self;

    // D-5 (ADR-0038): Micrometer metrics — dispatch timer + failure/retry counter.
    // The dispatch timer surfaces end-to-end latency per event type; the poison counter makes
    // the retry loop that was invisible (#20d) observable before it exhausts max-attempts.
    private final Timer dispatchTimer;
    private final Counter failureCounter;

    @Value("${erp.outbox.max-attempts:5}")
    private int maxAttempts;

    DomainEventDispatcher(DomainEventRepository repository,
                          List<DomainEventHandler> handlers,
                          ObjectProvider<DomainEventDispatcher> self,
                          MeterRegistry meterRegistry) {
        this.repository      = repository;
        this.self            = self;
        // Group handlers by their declared event type at construction time (eager — no per-poll map rebuild).
        this.handlersByType  = handlers.stream()
                .collect(Collectors.groupingBy(DomainEventHandler::eventType));
        // D-5: register metrics once at construction — cheap and thread-safe.
        this.dispatchTimer   = Timer.builder("erp.outbox.dispatch")
                .description("Time taken to dispatch a single domain event to all its handlers")
                .register(meterRegistry);
        this.failureCounter  = Counter.builder("erp.outbox.dispatch.failures")
                .description("Number of domain event dispatch failures / retries (poison-event signal)")
                .register(meterRegistry);
    }

    /**
     * Poll PENDING events oldest-first and dispatch each in its own per-event transaction.
     * fixedDelayString → delay between the end of one poll and the start of the next (no overlap).
     * Dispatch goes through the proxy ({@link #self}) so the per-event {@code REQUIRES_NEW} TX opens.
     */
    @Scheduled(fixedDelayString = "${erp.outbox.poll-interval-ms:1000}")
    void poll() {
        // Interleaved across companies (outbox fairness, MULTITENANCY-PLAN §14): one tenant's
        // backlog no longer holds every other tenant's events behind it. Identical to the old
        // oldest-first order on a single-company install. dispatchOne re-claims each id under
        // FOR UPDATE SKIP LOCKED, so reading ids rather than entities loses nothing.
        List<Long> batch = repository.findFairPendingBatchIds(maxAttempts, BATCH_SIZE);
        DomainEventDispatcher proxy = self.getObject();
        for (Long eventId : batch) {
            try {
                proxy.dispatchOne(eventId);
            } catch (RuntimeException ex) {
                // dispatchOne records handler failures itself; reaching here means even recording
                // failed (e.g. the database went away). Never let one event end the batch (D-7).
                log.error("Outbox: could not dispatch or record event id={}: {}",
                        eventId, ex.getMessage(), ex);
            }
        }
    }

    /**
     * Dispatch a single event: its handlers run in their own transaction, so each event's
     * success/failure commits independently — a later poison event does not roll back
     * already-applied ones (D-4). On failure the handlers' work rolls back as a whole and the failed
     * attempt is recorded in a separate transaction (INT-G03), so it is never lost with it.
     *
     * <p>Not transactional itself (each step opens its own transaction through the proxy), so it is
     * safe to call from inside another transaction too.
     */
    public void dispatchOne(Long eventId) {
        DomainEventDispatcher proxy = self.getObject();
        long startNs = System.nanoTime();
        boolean dispatched;
        try {
            dispatched = proxy.dispatchInOwnTx(eventId);
        } catch (Exception ex) {
            // A handler threw, or the dispatch could not commit because a handler swallowed a
            // failure that had already marked the transaction rollback-only. Either way nothing of
            // this attempt was applied; count it in a transaction of its own.
            proxy.recordFailureInOwnTx(eventId, ex);
            return;
        }
        if (dispatched) {
            // D-5: time the full handler chain for this event, commit included.
            dispatchTimer.record(System.nanoTime() - startNs, TimeUnit.NANOSECONDS);
        }
    }

    /**
     * Claims the event and runs its handlers in ONE new transaction; marks it DISPATCHED on
     * success. Throws whatever a handler throws, which rolls the whole attempt back. Internal to
     * {@link #dispatchOne} — public only so the call goes through the transactional proxy.
     *
     * @return true when handlers ran and the event was dispatched; false when it was skipped (not
     *         PENDING any more, locked by another instance) or had no handler
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean dispatchInOwnTx(Long eventId) {
        // Multi-instance-safe claim: FOR UPDATE SKIP LOCKED returns empty when the row is no longer
        // PENDING or is locked by another instance, so two pollers never dispatch the same event.
        DomainEvent event = repository.claimPendingForUpdate(eventId).orElse(null);
        if (event == null) {
            return false; // not PENDING, or claimed/locked by a concurrent runner — skip
        }

        List<DomainEventHandler> handlers = handlersByType.getOrDefault(event.getEventType(), List.of());

        if (handlers.isEmpty()) {
            // No registered handler — mark DISPATCHED and log (D-4 recommended default).
            log.debug("No handler registered for event_type='{}', uid='{}' — marking DISPATCHED",
                    event.getEventType(), event.getUid());
            event.markDispatched(Instant.now());
            repository.save(event);
            return false;
        }

        for (DomainEventHandler handler : handlers) {
            handler.handle(event);
        }
        event.markDispatched(Instant.now());
        repository.save(event);
        log.debug("Dispatched event uid='{}' type='{}'", event.getUid(), event.getEventType());
        return true;
    }

    /**
     * Counts one failed attempt in its OWN transaction (INT-G03): increments {@code attempt_count},
     * keeps the failure text for support (never shown to users), and parks the event {@code FAILED}
     * at the cap. Re-claims the row first: if another instance has dispatched or is holding it
     * meanwhile, that instance owns the outcome and nothing is written here. Internal to
     * {@link #dispatchOne} — public only so the call goes through the transactional proxy.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailureInOwnTx(Long eventId, Exception cause) {
        // D-5: increment failure counter — makes the poison-event retry loop (#20d) visible in metrics.
        failureCounter.increment();
        DomainEvent event = repository.claimPendingForUpdate(eventId).orElse(null);
        if (event == null) {
            log.warn("Failed to dispatch event id={} (no longer pending here — not recorded): {}",
                    eventId, describe(cause));
            return;
        }
        event.recordFailure(describe(cause), maxAttempts);
        repository.save(event);
        log.warn("Failed to dispatch event uid='{}' type='{}' attempt={} status={}: {}",
                event.getUid(), event.getEventType(), event.getAttemptCount(), event.getStatus(),
                describe(cause), cause);
    }

    /** The failure as support reads it in the log and {@code last_error}: message, else type. */
    private static String describe(Exception cause) {
        String message = cause.getMessage();
        return message != null && !message.isBlank() ? message : cause.getClass().getName();
    }
}
