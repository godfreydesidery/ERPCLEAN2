package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.erp.modules.gl.domain.dto.FiscalPeriodDto;
import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.domain.enums.PeriodStatus;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingSafeInvoker;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.sales.domain.dto.PosCashMovedPayload;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesInvoicePayment;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.SalesInvoicePaymentRepository;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** ADR-0076 D-4: the cash reclass journal of a sale posted into an already-closed shift. */
class LateOfflineSaleCashReclassTest {

    private static final long COMPANY = 7L;
    private static final long CASH_ACCT = 1000L;
    private static final long OVER_ACCT = 4900L;
    private static final long SHORT_ACCT = 5170L;
    private static final LocalDate CLOSE_DAY = LocalDate.of(2026, 12, 20);

    private final SalesInvoicePaymentRepository payments = mock(SalesInvoicePaymentRepository.class);
    private final GLConfigResolver glConfig = mock(GLConfigResolver.class);
    private final GLPostingService glPosting = mock(GLPostingService.class);
    private final GLPostingSafeInvoker glInvoker = mock(GLPostingSafeInvoker.class);
    private final FiscalCalendarService fiscal = mock(FiscalCalendarService.class);
    private final CompanyRepository companies = mock(CompanyRepository.class);
    private final CompanyCalendar calendar = mock(CompanyCalendar.class);
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final AuditService audit = mock(AuditService.class);
    private final RestaurantTipStore tips = mock(RestaurantTipStore.class);

    private LateOfflineSaleCashReclass reclass;
    private PosSession session;
    private SalesInvoice invoice;

    @BeforeEach
    void setUp() {
        reclass = new LateOfflineSaleCashReclass(payments, glConfig, glPosting, glInvoker, fiscal,
                companies, calendar, outbox, audit, tips);
        when(tips.lateCashTipsOf(any(), any())).thenReturn(
                new RestaurantTipStore.LateTips(BigDecimal.ZERO, null));
        when(tips.reclassedLateCashTips(any(), any())).thenReturn(BigDecimal.ZERO);
        Instant closedAt = Instant.parse("2026-12-20T18:00:00Z");
        session = mock(PosSession.class);
        when(session.getId()).thenReturn(11L);
        when(session.getUid()).thenReturn("SESSIONUID");
        when(session.getCompanyId()).thenReturn(COMPANY);
        when(session.getBranchId()).thenReturn(3L);
        when(session.getSessionNumber()).thenReturn("POS-0009");
        when(session.getClosedAt()).thenReturn(closedAt);
        invoice = mock(SalesInvoice.class);
        when(invoice.getId()).thenReturn(21L);
        when(invoice.getUid()).thenReturn("INVOICEUID");
        when(invoice.getInvoiceNumber()).thenReturn("INV-0042");
        when(calendar.dateOf(COMPANY, closedAt)).thenReturn(CLOSE_DAY);
        when(companies.findScopedById(COMPANY)).thenReturn(Optional.empty());
        ChartOfAccount cashAcct = account(CASH_ACCT);
        ChartOfAccount overAcct = account(OVER_ACCT);
        ChartOfAccount shortAcct = account(SHORT_ACCT);
        when(glConfig.resolve(COMPANY, GlConfigKey.CASH)).thenReturn(cashAcct);
        when(glConfig.resolve(COMPANY, GlConfigKey.POS_CASH_OVER)).thenReturn(overAcct);
        when(glConfig.resolve(COMPANY, GlConfigKey.POS_CASH_SHORT)).thenReturn(shortAcct);
        when(fiscal.listPeriods(COMPANY)).thenReturn(List.of(period(PeriodStatus.OPEN)));
        JournalEntryDto posted = journal("JOURNALUID");
        when(glPosting.post(any())).thenReturn(posted);
    }

    @Test
    void split_takesTheRemainingOverFirst_thenShort() {
        assertThat(LateOfflineSaleCashReclass.split(new BigDecimal("11800"), BigDecimal.ZERO,
                new BigDecimal("11800")))
                .containsExactly(new BigDecimal("11800"), new BigDecimal("0"));
        assertThat(LateOfflineSaleCashReclass.split(new BigDecimal("5000"), new BigDecimal("2000"),
                new BigDecimal("11800")))
                .as("3,000 of over left on the shift; the rest is a shortage")
                .containsExactly(new BigDecimal("3000"), new BigDecimal("8800"));
        assertThat(LateOfflineSaleCashReclass.split(new BigDecimal("-500"), BigDecimal.ZERO,
                new BigDecimal("1000")))
                .as("a shift that was short has no over to explain")
                .containsExactly(BigDecimal.ZERO, new BigDecimal("1000"));
        assertThat(LateOfflineSaleCashReclass.split(null, null, new BigDecimal("1000")))
                .containsExactly(BigDecimal.ZERO, new BigDecimal("1000"));
    }

    @Test
    void cashWithinTheOver_isMovedOutOfCashOver_datedTheCloseDay() {
        when(session.getVarianceAmount()).thenReturn(new BigDecimal("11800"));
        cashTenders("20000", "8200");   // 11,800 net cash
        when(payments.sumReclassedLateCashByPosSession(eq(COMPANY), eq(11L), any(), eq(21L)))
                .thenReturn(BigDecimal.ZERO);

        var result = reclass.reclass(session, invoice);

        assertThat(result.cashAmount()).isEqualByComparingTo("11800");
        assertThat(result.fromOverAmount()).isEqualByComparingTo("11800");
        assertThat(result.toShortAmount()).isEqualByComparingTo("0");
        assertThat(result.glPending()).isFalse();
        JournalEntryDraft draft = postedDraft();
        assertThat(draft.postingDate()).isEqualTo(CLOSE_DAY);
        assertThat(draft.sourceType()).isEqualTo(JournalSourceType.POS_VARIANCE);
        assertThat(draft.sourceRef()).isEqualTo("INVOICEUID");
        assertThat(draft.description()).contains("INV-0042").contains("POS-0009");
        assertThat(draft.lines()).hasSize(2);
        assertThat(draft.lines().get(0).accountId()).isEqualTo(OVER_ACCT);
        assertThat(draft.lines().get(0).debitAmount()).isEqualByComparingTo("11800");
        assertThat(draft.lines().get(1).accountId()).isEqualTo(CASH_ACCT);
        assertThat(draft.lines().get(1).creditAmount()).isEqualByComparingTo("11800");

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(DomainEventType.POS_CASH_MOVED), eq(DomainEventType.AGG_POS_SESSION),
                eq(11L), eq("SESSIONUID"), eq(COMPANY), eq(3L), payload.capture());
        PosCashMovedPayload p = (PosCashMovedPayload) payload.getValue();
        assertThat(p.kind()).isEqualTo(PosCashMovedPayload.KIND_VARIANCE);
        assertThat(p.sourceUid()).as("one cash-book row per late sale").isEqualTo("INVOICEUID");
        assertThat(p.journalEntryUid()).isEqualTo("JOURNALUID");
        verify(audit).record(any());
    }

    @Test
    void noOverOnTheShift_theCashIsAShortage() {
        when(session.getVarianceAmount()).thenReturn(BigDecimal.ZERO);
        cashTenders("5000", null);
        when(payments.sumReclassedLateCashByPosSession(eq(COMPANY), eq(11L), any(), eq(21L)))
                .thenReturn(BigDecimal.ZERO);

        var result = reclass.reclass(session, invoice);

        assertThat(result.fromOverAmount()).isEqualByComparingTo("0");
        assertThat(result.toShortAmount()).isEqualByComparingTo("5000");
        JournalEntryDraft draft = postedDraft();
        assertThat(draft.lines()).extracting(JournalEntryDraft.LineDraft::accountId)
                .containsExactly(SHORT_ACCT, CASH_ACCT);
        verify(glConfig, never()).resolve(COMPANY, GlConfigKey.POS_CASH_OVER);
    }

    @Test
    void anOverAlreadyExplainedByEarlierLateSales_isNotUsedTwice() {
        when(session.getVarianceAmount()).thenReturn(new BigDecimal("10000"));
        cashTenders("6000", null);
        when(payments.sumReclassedLateCashByPosSession(eq(COMPANY), eq(11L), any(), eq(21L)))
                .thenReturn(new BigDecimal("7000"));

        var result = reclass.reclass(session, invoice);

        assertThat(result.fromOverAmount()).isEqualByComparingTo("3000");
        assertThat(result.toShortAmount()).isEqualByComparingTo("3000");
        JournalEntryDraft draft = postedDraft();
        assertThat(draft.lines()).extracting(JournalEntryDraft.LineDraft::accountId)
                .containsExactly(OVER_ACCT, SHORT_ACCT, CASH_ACCT);
        BigDecimal dr = draft.lines().stream().map(JournalEntryDraft.LineDraft::debitAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cr = draft.lines().stream().map(JournalEntryDraft.LineDraft::creditAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(dr).as("balanced").isEqualByComparingTo(cr);
    }

    @Test
    void aSaleWithoutCash_movesNothing() {
        SalesInvoicePayment mobile = mock(SalesInvoicePayment.class);
        when(mobile.getTenderType()).thenReturn(TenderType.MOBILE_MONEY);
        when(mobile.getAmount()).thenReturn(new BigDecimal("5000"));
        when(payments.findByInvoiceId(21L)).thenReturn(List.of(mobile));

        var result = reclass.reclass(session, invoice);

        assertThat(result.cashAmount()).isEqualByComparingTo("0");
        verifyNoInteractions(glPosting, glInvoker, outbox, audit);
    }

    @Test
    void aClosedPeriod_sendsTheJournalToThePostingExceptions() {
        when(session.getVarianceAmount()).thenReturn(new BigDecimal("5000"));
        cashTenders("5000", null);
        when(payments.sumReclassedLateCashByPosSession(eq(COMPANY), eq(11L), any(), anyLong()))
                .thenReturn(BigDecimal.ZERO);
        when(fiscal.listPeriods(COMPANY)).thenReturn(List.of(period(PeriodStatus.CLOSED)));
        when(glInvoker.postInNewTx(any())).thenReturn(null);

        var result = reclass.reclass(session, invoice);

        assertThat(result.glPending()).isTrue();
        verify(glPosting, never()).post(any());
        verify(outbox, never()).publish(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void unmappedOverShortAccounts_refuseWithAFriendlySentence() {
        when(session.getVarianceAmount()).thenReturn(new BigDecimal("5000"));
        cashTenders("5000", null);
        when(payments.sumReclassedLateCashByPosSession(eq(COMPANY), eq(11L), any(), anyLong()))
                .thenReturn(BigDecimal.ZERO);
        when(glConfig.resolve(COMPANY, GlConfigKey.POS_CASH_OVER))
                .thenThrow(new IllegalStateException("gl_config POS_CASH_OVER missing for company 7"));

        assertThatThrownBy(() -> reclass.reclass(session, invoice))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("over/short accounts are not set up")
                .hasMessageNotContaining("gl_config");
    }

    // ------------------------------------------------------------------------- helpers

    private void cashTenders(String amount, String change) {
        SalesInvoicePayment cash = mock(SalesInvoicePayment.class);
        when(cash.getTenderType()).thenReturn(TenderType.CASH);
        when(cash.getAmount()).thenReturn(new BigDecimal(amount));
        when(cash.getChangeAmount()).thenReturn(change == null ? null : new BigDecimal(change));
        when(payments.findByInvoiceId(21L)).thenReturn(List.of(cash));
    }

    private JournalEntryDraft postedDraft() {
        ArgumentCaptor<JournalEntryDraft> captor = ArgumentCaptor.forClass(JournalEntryDraft.class);
        verify(glPosting).post(captor.capture());
        return captor.getValue();
    }

    private static ChartOfAccount account(long id) {
        ChartOfAccount a = mock(ChartOfAccount.class);
        when(a.getId()).thenReturn(id);
        return a;
    }

    private static FiscalPeriodDto period(PeriodStatus status) {
        return new FiscalPeriodDto(1L, "P", COMPANY, 1L, 12, CLOSE_DAY.withDayOfMonth(1),
                CLOSE_DAY.withDayOfMonth(31), status, null);
    }

    private static JournalEntryDto journal(String uid) {
        return new JournalEntryDto(5L, uid, COMPANY, "B1", CLOSE_DAY, 1L, "x",
                JournalSourceType.POS_VARIANCE, "INVOICEUID", null, null, false, "TZS",
                BigDecimal.ONE, BigDecimal.ONE, Instant.now(), List.of());
    }
}
