package com.erp.modules.ar.events;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.IdempotencyGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

/** G-14 / INT-G05: an open-item failure must surface to the outbox, never be swallowed. */
class ArSalePostedHandlerFailureTest {

    private final IdempotencyGuard guard = mock(IdempotencyGuard.class);
    private final ArOpenItemCreator creator = mock(ArOpenItemCreator.class);
    private final ArSalePostedHandler handler =
            new ArSalePostedHandler(guard, creator, new ObjectMapper());

    private static DomainEvent event() {
        String json = "{\"invoiceUid\":\"INV1\",\"companyId\":1,\"branchId\":2,"
                + "\"invoiceNumber\":\"S-1\"}";
        return new DomainEvent(DomainEventType.SALE_FINALISED, DomainEventType.AGG_SALES_INVOICE,
                5L, "INV1", 1L, 2L, json);
    }

    @Test
    void creationFailure_rethrows_andIsNotMarkedProcessed() {
        doThrow(new IllegalStateException("boom")).when(creator)
                .createOpenItemIfCredit(any(), any(), any(), any());
        assertThrows(IllegalStateException.class, () -> handler.handle(event()));
        verify(guard, never()).markProcessed(any(), any());
    }

    @Test
    void success_marksProcessed() {
        DomainEvent e = event();
        handler.handle(e);
        verify(guard).markProcessed(ArSalePostedHandler.CONSUMER, e.getUid());
    }
}
