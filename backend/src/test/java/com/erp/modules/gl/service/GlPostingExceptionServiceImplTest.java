package com.erp.modules.gl.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.gl.domain.dto.GlPostingRepostResultDto;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.repository.GlConfigRepository;
import com.erp.modules.gl.repository.JournalBatchRepository;
import com.erp.modules.gl.repository.JournalEntryRepository;
import com.erp.modules.gl.repository.JournalLineRepository;
import com.erp.modules.sales.service.SalesInvoiceService;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditLog;
import com.erp.platform.audit.AuditOpenItemsQuery;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.ScopeGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Re-post of a SALE_VOID posting exception whose sale never reached the ledger. */
class GlPostingExceptionServiceImplTest {

    private static final Long COMPANY = 7L;
    private static final String EX_UID = "EXC00000000000000000000001";
    private static final String INVOICE = "INV00000000000000000000001";

    private AuditOpenItemsQuery openItems;
    private JournalEntryRepository entries;
    private SalesInvoiceService salesInvoices;
    private GlPostingExceptionDismissalService dismissal;
    private GlPostingRetryHandler handler;
    private GlPostingExceptionServiceImpl service;

    @BeforeEach
    void setUp() {
        openItems = mock(AuditOpenItemsQuery.class);
        entries = mock(JournalEntryRepository.class);
        salesInvoices = mock(SalesInvoiceService.class);
        dismissal = mock(GlPostingExceptionDismissalService.class);
        handler = mock(GlPostingRetryHandler.class);
        when(handler.supports(any())).thenReturn(true);
        service = new GlPostingExceptionServiceImpl(openItems, mock(AuditService.class), entries,
                mock(JournalBatchRepository.class), new GlPostingFailureRecorder(mock(AuditService.class), openItems, entries),
                List.of(handler), mock(ScopeGuard.class), new ObjectMapper(), salesInvoices,
                mock(GlConfigRepository.class), mock(JournalLineRepository.class),
                mock(CompanyCalendar.class), mock(OutboxPublisher.class), dismissal);

        AuditLog failed = mock(AuditLog.class);
        when(failed.getDetail()).thenReturn("{\"kind\":\"SALE_VOID\",\"sourceType\":\"SALES_REVERSAL\","
                + "\"sourceRef\":\"" + INVOICE + "\",\"postingDate\":\"2026-12-01\"}");
        when(openItems.findByTargets(eq(COMPANY), anyString(), eq(AuditActions.GL_POSTING_FAILED),
                any())).thenReturn(List.of(failed));
        when(openItems.findByTargets(eq(COMPANY), anyString(), eq(AuditActions.GL_POSTING_RESOLVED),
                any())).thenReturn(List.of());
        when(salesInvoices.isVoid(COMPANY, INVOICE)).thenReturn(true);
        when(entries.countByCompanyIdAndSourceTypeAndSourceRef(COMPANY, JournalSourceType.SALES,
                INVOICE)).thenReturn(0L);
    }

    private void saleExceptionOpen(boolean open) {
        when(openItems.existsOpenItem(eq(COMPANY), anyString(), eq(AuditActions.GL_POSTING_FAILED),
                eq(AuditActions.GL_POSTING_RESOLVED), eq("SALE"), eq("SALES"), eq(INVOICE)))
                .thenReturn(open);
    }

    @Test
    void voidedSaleNeverPosted_noOpenSaleException_closedAsNotNeeded() {
        saleExceptionOpen(false);

        GlPostingRepostResultDto result = service.repost(COMPANY, EX_UID, null);

        assertThat(result.outcome()).isEqualTo(GlPostingExceptionDismissalService.NOT_NEEDED);
        verify(dismissal).dismissOne(eq(COMPANY), eq(EX_UID),
                eq(GlPostingExceptionServiceImpl.VOID_NEVER_POSTED_NOTE));
        verify(handler, never()).repost(any());
    }

    @Test
    void voidedSale_withOpenSaleException_keepsTheRepostSaleFirstRefusal() {
        saleExceptionOpen(true);
        when(handler.repost(any())).thenThrow(new ConflictException(
                "The sale itself is not in the ledger yet. Re-post the sale's own posting "
                        + "exception first, then this one."));

        assertThatThrownBy(() -> service.repost(COMPANY, EX_UID, null))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Re-post the sale's own posting exception first");
        verify(dismissal, never()).dismissOne(anyLong(), anyString(), anyString());
    }

    @Test
    void list_salesRowWithoutRecordedNumber_resolvesTheInvoiceNumber() {
        AuditLog row = mock(AuditLog.class);
        when(row.getTargetUid()).thenReturn(EX_UID);
        when(row.getDetail()).thenReturn("{\"kind\":\"SALE\",\"sourceType\":\"SALES\","
                + "\"sourceRef\":\"" + INVOICE + "\",\"documentNumber\":null,"
                + "\"postingDate\":\"2026-12-01\"}");
        when(openItems.findOpenItems(eq(COMPANY), anyString(), anyString(), anyString(), any(),
                any(), any(), eq(false), any())).thenReturn(new PageImpl<>(List.of(row)));
        when(salesInvoices.findInvoiceNumber(COMPANY, INVOICE)).thenReturn(Optional.of("INV-6200"));

        var dto = service.list(COMPANY, "SALES", null, null, false, Pageable.unpaged())
                .getContent().get(0);

        assertThat(dto.documentNumber()).isEqualTo("INV-6200");
        assertThat(dto.sourceRef()).isEqualTo(INVOICE);
    }
}
