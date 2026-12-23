package com.erp.modules.ar.events;

import com.erp.modules.sales.domain.dto.SaleFinalisedPayload;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventHandler;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.IdempotencyGuard;
import com.erp.platform.security.RequestContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumes {@code SALE.FINALISED} — for CREDIT_ACCOUNT customers creates an AR open item.
 * Posts NOTHING to GL (the SalesPostingHandler already debited 1200 — BR-AR-02, D-5).
 *
 * <p>Consumer marker {@code AR.SALE_POST} (distinct from GL.SALES_POST / STOCK_*) so it dedupes
 * on its own progress (ADR-0009 D-6, ADR-0014 D-5).
 *
 * <p><b>A failure is loud, not silent</b> (gap review G-14 / INT-G05). The insert runs in
 * {@link ArOpenItemCreator}'s own REQUIRES_NEW transaction; if it fails the handler rethrows
 * WITHOUT writing its idempotency marker, so the outbox counts an attempt, retries, and finally
 * parks the event FAILED where operators see it and can replay it. {@code noRollbackFor} keeps the
 * rethrow from marking the dispatcher's shared transaction rollback-only: the stock / GL / cash-book
 * handlers of the same event keep their committed work, and the event's failure bookkeeping is
 * saved. Retries are safe - the creator skips an invoice that already has an open item
 * ({@code uq_ar_invoice_source_sale} backs that up).
 */
@Component
public class ArSalePostedHandler implements DomainEventHandler {

    private static final Logger log = LoggerFactory.getLogger(ArSalePostedHandler.class);

    static final String CONSUMER = "AR.SALE_POST";

    private final IdempotencyGuard guard;
    private final ArOpenItemCreator creator;
    private final ObjectMapper objectMapper;

    public ArSalePostedHandler(IdempotencyGuard guard, ArOpenItemCreator creator,
                               ObjectMapper objectMapper) {
        this.guard        = guard;
        this.creator      = creator;
        this.objectMapper = objectMapper;
    }

    @Override
    public String eventType() {
        return DomainEventType.SALE_FINALISED;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = Exception.class)
    public void handle(DomainEvent event) {
        // 1. Primary dedup (ADR-0009 D-6a)
        if (guard.alreadyProcessed(CONSUMER, event.getUid())) {
            log.debug("ArSalePostedHandler: event uid={} already processed — skipping", event.getUid());
            return;
        }

        SaleFinalisedPayload payload = deserialise(event.getPayload());
        Long companyId = event.getCompanyId();
        Long branchId  = event.getBranchId();

        // 2. System RequestContext (mirrors SalesPostingHandler pattern)
        RequestContext.Principal previous = RequestContext.get();
        RequestContext.set(RequestContext.Principal.system(companyId, branchId));
        try {
            creator.createOpenItemIfCredit(event, payload, companyId, branchId);
        } catch (RuntimeException ex) {
            log.warn("ArSalePostedHandler: open-item creation failed for invoice uid={} company={} "
                            + "— event will be retried. error={}",
                    payload.invoiceUid(), companyId, ex.getMessage());
            throw ex;
        } finally {
            if (previous == null) RequestContext.clear();
            else RequestContext.set(previous);
        }

        // 3. Mark processed in same TX (ADR-0009 D-6a)
        guard.markProcessed(CONSUMER, event.getUid());
    }

    private SaleFinalisedPayload deserialise(String json) {
        try {
            return objectMapper.readValue(json, SaleFinalisedPayload.class);
        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    "Cannot deserialise SaleFinalisedPayload: " + ex.getMessage(), ex);
        }
    }
}
