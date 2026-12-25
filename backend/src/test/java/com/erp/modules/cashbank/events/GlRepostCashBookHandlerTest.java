package com.erp.modules.cashbank.events;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.cashbank.domain.enums.CashTxnType;
import com.erp.modules.cashbank.service.CashBookJournalMirror;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.IdempotencyGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class GlRepostCashBookHandlerTest {

    private final IdempotencyGuard guard = mock(IdempotencyGuard.class);
    private final CashBookJournalMirror mirror = mock(CashBookJournalMirror.class);
    private final GlRepostCashBookHandler handler =
            new GlRepostCashBookHandler(guard, mirror, new ObjectMapper());

    private static DomainEvent event(String mirrorKind) {
        String json = "{\"mirror\":\"" + mirrorKind + "\",\"sourceRef\":\"SRC1\","
                + "\"documentNumber\":\"INV-1\",\"journalUid\":\"J1\",\"companyId\":1,\"branchId\":2}";
        return new DomainEvent(DomainEventType.GL_SALE_REPOSTED,
                DomainEventType.AGG_GL_POSTING_EXCEPTION, 9L, "EX1", 1L, 2L, json);
    }

    @Test
    void sale_isMirroredAndMarked() {
        when(mirror.mirrorSale(1L, 2L, "SRC1", "INV-1")).thenReturn(2);
        DomainEvent e = event("SALE");
        handler.handle(e);
        verify(mirror).mirrorSale(1L, 2L, "SRC1", "INV-1");
        verify(guard).markProcessed(GlRepostCashBookHandler.CONSUMER, e.getUid());
    }

    @Test
    void voidAndReturn_useTheirOwnMirror() {
        when(mirror.mirrorSaleVoid(1L, 2L, "SRC1", "INV-1")).thenReturn(1);
        when(mirror.mirrorSaleReturn(1L, 2L, "SRC1", "INV-1")).thenReturn(0);
        handler.handle(event("SALE_VOID"));
        handler.handle(event("SALE_RETURN"));
        verify(mirror).mirrorSaleVoid(1L, 2L, "SRC1", "INV-1");
        verify(mirror).mirrorSaleReturn(1L, 2L, "SRC1", "INV-1");
    }

    @Test
    void lateSaleCashReclass_isMirroredAsPosVariance_underTheInvoiceUid() {
        when(mirror.mirrorPosCash(1L, 2L, CashTxnType.POS_VARIANCE, "SRC1", "J1", "INV-1"))
                .thenReturn(1);
        DomainEvent e = event("POS_CASH_VARIANCE");
        handler.handle(e);
        verify(mirror).mirrorPosCash(1L, 2L, CashTxnType.POS_VARIANCE, "SRC1", "J1", "INV-1");
        verify(guard).markProcessed(GlRepostCashBookHandler.CONSUMER, e.getUid());
    }

    @Test
    void alreadyMirrored_returnsZero_stillMarked() {
        when(mirror.mirrorSale(any(), any(), any(), any())).thenReturn(0);
        DomainEvent e = event("SALE");
        handler.handle(e);
        verify(guard).markProcessed(GlRepostCashBookHandler.CONSUMER, e.getUid());
    }

    @Test
    void journalStillMissing_failsSoOutboxRetries() {
        when(mirror.mirrorSale(any(), any(), any(), any())).thenReturn(-1);
        DomainEvent e = event("SALE");
        assertThrows(IllegalStateException.class, () -> handler.handle(e));
        verify(guard, never()).markProcessed(any(), any());
    }

    @Test
    void redelivery_isNoOp() {
        DomainEvent e = event("SALE");
        when(guard.alreadyProcessed(GlRepostCashBookHandler.CONSUMER, e.getUid())).thenReturn(true);
        handler.handle(e);
        verify(mirror, never()).mirrorSale(any(), any(), any(), any());
    }
}
