package com.erp.modules.cashbank.events;

import com.erp.modules.cashbank.service.CashBookJournalMirror;
import com.erp.modules.gl.domain.dto.GlSaleRepostedPayload;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventHandler;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.IdempotencyGuard;
import com.erp.platform.security.RequestContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Back-fills the cash book after a Posting Exceptions re-post (gap review G-14 / INT-G04).
 *
 * <p>When a sale's GL posting failed, {@link SaleCashBookHandler} found no journal, wrote nothing
 * and marked its event processed; nothing ever came back for it. The re-post now raises
 * {@code GL.SALE.REPOSTED}; this handler runs the same mirror the original handler would have.
 * Idempotent: the mirror skips a source that already has rows (the original handler did mirror),
 * and the guard marker stops a redelivery. Unlike the original handler a failure here is NOT
 * swallowed - the outbox retries it and parks it FAILED where an operator can see it. This is the
 * event's only consumer, so nothing else shares its transaction.
 */
@Component
public class GlRepostCashBookHandler implements DomainEventHandler {

    static final String CONSUMER = "CASHBANK.GL_REPOST";

    private final IdempotencyGuard guard;
    private final CashBookJournalMirror mirror;
    private final ObjectMapper objectMapper;

    public GlRepostCashBookHandler(IdempotencyGuard guard, CashBookJournalMirror mirror,
                                   ObjectMapper objectMapper) {
        this.guard = guard;
        this.mirror = mirror;
        this.objectMapper = objectMapper;
    }

    @Override
    public String eventType() {
        return DomainEventType.GL_SALE_REPOSTED;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(DomainEvent event) {
        if (guard.alreadyProcessed(CONSUMER, event.getUid())) {
            return;
        }
        RequestContext.Principal previous = RequestContext.get();
        RequestContext.set(RequestContext.Principal.system(event.getCompanyId(), event.getBranchId()));
        try {
            GlSaleRepostedPayload p = objectMapper.readValue(event.getPayload(),
                    GlSaleRepostedPayload.class);
            int written = switch (p.mirror()) {
                case GlSaleRepostedPayload.SALE -> mirror.mirrorSale(event.getCompanyId(),
                        event.getBranchId(), p.sourceRef(), p.documentNumber());
                case GlSaleRepostedPayload.SALE_VOID -> mirror.mirrorSaleVoid(event.getCompanyId(),
                        event.getBranchId(), p.sourceRef(), p.documentNumber());
                case GlSaleRepostedPayload.SALE_RETURN -> mirror.mirrorSaleReturn(
                        event.getCompanyId(), event.getBranchId(), p.sourceRef(),
                        p.documentNumber());
                default -> throw new IllegalStateException("Unknown cash-book mirror " + p.mirror());
            };
            if (written < 0) {
                // The journal is still not visible - fail so the outbox retries rather than
                // marking the back-fill done.
                throw new IllegalStateException(
                        "The re-posted journal for " + p.sourceRef() + " is not in the ledger yet.");
            }
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot read the re-post event: " + ex.getMessage(), ex);
        } finally {
            SaleCashBookHandler.restore(previous);
        }
        guard.markProcessed(CONSUMER, event.getUid());
    }
}
