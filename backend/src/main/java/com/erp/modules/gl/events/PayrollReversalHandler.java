package com.erp.modules.gl.events;

import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.repository.JournalEntryRepository;
import com.erp.modules.gl.service.GLPostingSafeInvoker;
import com.erp.modules.hr.domain.event.PayrollReversedPayload;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventHandler;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.IdempotencyGuard;
import com.erp.platform.security.RequestContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumes {@code PAYROLL.REVERSED} — posts a GL reversal for the original payroll journal
 * (ADR-0032 D-9). Mirrors {@link PayrollPostingHandler} idempotency pattern.
 */
@Component
public class PayrollReversalHandler implements DomainEventHandler {

    private static final Logger log = LoggerFactory.getLogger(PayrollReversalHandler.class);

    static final String CONSUMER = "GL.PAYROLL_REVERSAL";

    private final IdempotencyGuard     guard;
    private final GLPostingSafeInvoker safeInvoker;
    private final ObjectMapper         objectMapper;
    private final JournalEntryRepository journalEntries;

    public PayrollReversalHandler(IdempotencyGuard guard,
                                   GLPostingSafeInvoker safeInvoker,
                                   ObjectMapper objectMapper,
                                   JournalEntryRepository journalEntries) {
        this.guard        = guard;
        this.safeInvoker  = safeInvoker;
        this.objectMapper = objectMapper;
        this.journalEntries = journalEntries;
    }

    @Override
    public String eventType() {
        return DomainEventType.PAYROLL_REVERSED;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(DomainEvent event) {
        if (guard.alreadyProcessed(CONSUMER, event.getUid())) {
            log.debug("PayrollReversalHandler: event uid={} already processed — skipping", event.getUid());
            return;
        }

        PayrollReversedPayload payload = deserialise(event.getPayload());

        RequestContext.Principal previous = RequestContext.get();
        RequestContext.set(RequestContext.Principal.system(event.getCompanyId(), event.getBranchId()));
        try {
            // The run's glEntryUid is only set when the first posting succeeded; a re-post from the
            // posting-exception screen never sets it. So also find the run's live journal by
            // source, and reverse every live one (INT-G21).
            java.util.LinkedHashSet<String> toReverse = new java.util.LinkedHashSet<>();
            if (payload.originalGlEntryUid() != null) {
                toReverse.add(payload.originalGlEntryUid());
            }
            List<String> live = journalEntries.findLiveUidsBySource(
                    event.getCompanyId(), JournalSourceType.PAYROLL, payload.runUid());
            toReverse.addAll(live);
            if (toReverse.isEmpty()) {
                log.warn("PayrollReversalHandler: no GL journal found for run {} — "
                        + "no reversal posted. event uid={}", payload.runNumber(), event.getUid());
            }
            for (String originalUid : toReverse) {
                safeInvoker.postReversalInNewTx(
                        originalUid,
                        payload.payDate(),
                        JournalSourceType.PAYROLL,
                        payload.runUid(),
                        null);
                log.info("PayrollReversalHandler: GL reversal posted for payroll run {} company={}.",
                        payload.runNumber(), event.getCompanyId());
            }
        } catch (Exception ex) {
            log.warn("PayrollReversalHandler: GL reversal failed for run uid={} company={} — "
                            + "error={} event uid={}",
                    payload.runUid(), event.getCompanyId(), ex.getMessage(), event.getUid());
        } finally {
            if (previous == null) {
                RequestContext.clear();
            } else {
                RequestContext.set(previous);
            }
        }

        guard.markProcessed(CONSUMER, event.getUid());
    }

    private PayrollReversedPayload deserialise(String json) {
        try {
            return objectMapper.readValue(json, PayrollReversedPayload.class);
        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    "Cannot deserialise PayrollReversedPayload: " + ex.getMessage(), ex);
        }
    }
}
