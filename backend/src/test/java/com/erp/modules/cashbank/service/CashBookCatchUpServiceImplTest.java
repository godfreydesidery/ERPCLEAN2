package com.erp.modules.cashbank.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.cashbank.domain.dto.CashBookCatchUpDto;
import com.erp.modules.cashbank.domain.dto.CashBookCatchUpRowDto;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditLog;
import com.erp.platform.audit.AuditOpenItemsQuery;
import com.erp.platform.audit.AuditService;
import com.erp.platform.security.ScopeGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/** G-14: the cash-book catch-up finds re-posted documents without cash rows and back-fills them. */
class CashBookCatchUpServiceImplTest {

    private static final Long CO = 1L;

    private final AuditOpenItemsQuery openItems = mock(AuditOpenItemsQuery.class);
    private final CashBookJournalMirror mirror = mock(CashBookJournalMirror.class);
    private final AuditService audit = mock(AuditService.class);
    private final ScopeGuard scopeGuard = mock(ScopeGuard.class);
    private final CashBookCatchUpServiceImpl service = new CashBookCatchUpServiceImpl(
            openItems, mirror, audit, scopeGuard, new ObjectMapper());

    private static AuditLog failed(String targetUid, String kind, String sourceType, String ref,
                                   String docNo) {
        AuditLog row = mock(AuditLog.class);
        when(row.getTargetUid()).thenReturn(targetUid);
        when(row.getBranchId()).thenReturn(7L);
        when(row.getDetail()).thenReturn("{\"kind\":\"" + kind + "\",\"sourceType\":\"" + sourceType
                + "\",\"sourceRef\":\"" + ref + "\",\"documentNumber\":\"" + docNo + "\"}");
        return row;
    }

    private static AuditLog resolved(String targetUid, String outcome, String journalUid) {
        AuditLog row = mock(AuditLog.class);
        when(row.getTargetUid()).thenReturn(targetUid);
        when(row.getDetail()).thenReturn("{\"outcome\":\"" + outcome + "\",\"journalEntryUid\":"
                + (journalUid == null ? "null" : "\"" + journalUid + "\"") + "}");
        return row;
    }

    private void exceptions(List<AuditLog> failedRows, List<AuditLog> resolutions) {
        when(openItems.findOpenItems(eq(CO), anyString(), anyString(), anyString(), any(), any(),
                any(), anyBoolean(), any())).thenReturn(
                new PageImpl<>(failedRows, PageRequest.of(0, 200), failedRows.size()));
        when(openItems.findByTargets(eq(CO), anyString(), eq(AuditActions.GL_POSTING_RESOLVED),
                any())).thenReturn(resolutions);
    }

    @Test
    void dryRun_listsOnlyResolvedDocumentsStillMissingFromTheCashBook_andWritesNothing() {
        exceptions(List.of(
                        failed("E1", "SALE", "SALES", "INV1", "INV-1"),
                        failed("E2", "SALE", "SALES", "INV2", "INV-2"),      // already mirrored
                        failed("E3", "SALE", "SALES", "INV3", "INV-3"),      // still open
                        failed("E4", "STOCK_RECEIPT", "STOCK_RECEIPT", "GRN4", "GRN-4")),
                List.of(resolved("E1", "REPOSTED", "J1"), resolved("E2", "ALREADY_POSTED", "J2"),
                        resolved("E4", "REPOSTED", "J4")));
        when(mirror.pendingRows("SALE", CO, "INV1", "J1")).thenReturn(1);
        when(mirror.pendingRows("SALE", CO, "INV2", "J2")).thenReturn(0);

        CashBookCatchUpDto result = service.dryRun(CO);

        assertThat(result.dryRun()).isTrue();
        assertThat(result.found()).isEqualTo(1);
        assertThat(result.rows()).singleElement().satisfies(r -> {
            assertThat(r.sourceRef()).isEqualTo("INV1");
            assertThat(r.documentNumber()).isEqualTo("INV-1");
            assertThat(r.outcome()).isEqualTo(CashBookCatchUpRowDto.WILL_WRITE);
        });
        verify(mirror, never()).mirrorSale(anyLong(), anyLong(), anyString(), anyString());
        verify(audit, never()).recordInScope(any(), any(), any());
    }

    @Test
    void run_backFillsThroughTheSameMirror_withTheExceptionsBranch_andAudits() {
        exceptions(List.of(
                        failed("E1", "SALE", "SALES", "INV1", "INV-1"),
                        failed("E5", "JOURNAL_DRAFT", "POS_VARIANCE", "INV5", "Late sale")),
                List.of(resolved("E1", "REPOSTED", "J1"), resolved("E5", "REPOSTED", "J5")));
        when(mirror.pendingRows(anyString(), eq(CO), anyString(), anyString())).thenReturn(1);
        when(mirror.mirrorSale(CO, 7L, "INV1", "INV-1")).thenReturn(1);
        when(mirror.mirrorPosCash(eq(CO), eq(7L),
                eq(com.erp.modules.cashbank.domain.enums.CashTxnType.POS_VARIANCE), eq("INV5"),
                eq("J5"), anyString())).thenReturn(-1);

        CashBookCatchUpDto result = service.run(CO);

        assertThat(result.dryRun()).isFalse();
        assertThat(result.found()).isEqualTo(2);
        assertThat(result.written()).isEqualTo(1);
        assertThat(result.failed()).isEqualTo(1);
        assertThat(result.rows()).extracting(CashBookCatchUpRowDto::outcome)
                .containsExactly(CashBookCatchUpRowDto.WRITTEN, CashBookCatchUpRowDto.FAILED);
        verify(audit).recordInScope(any(AuditEvent.class), eq(CO), any());
    }

    @Test
    void aDocumentReportedTwiceIsHandledOnce() {
        exceptions(List.of(
                        failed("E1", "SALE", "SALES", "INV1", "INV-1"),
                        failed("E2", "SALE", "SALES", "INV1", "INV-1")),
                List.of(resolved("E1", "REPOSTED", "J1"), resolved("E2", "REPOSTED", "J1")));
        when(mirror.pendingRows(anyString(), eq(CO), anyString(), anyString())).thenReturn(2);

        assertThat(service.dryRun(CO).found()).isEqualTo(1);
    }

    @Test
    void aResolutionWithoutAJournal_isIgnored() {
        exceptions(List.of(failed("E1", "SALE", "SALES", "INV1", "INV-1")),
                List.of(resolved("E1", "REPOSTED", null)));

        assertThat(service.dryRun(CO).found()).isZero();
        verify(mirror, never()).pendingRows(anyString(), anyLong(), anyString(), anyString());
    }
}
