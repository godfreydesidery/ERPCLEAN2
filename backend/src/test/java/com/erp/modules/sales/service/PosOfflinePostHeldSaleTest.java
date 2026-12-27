package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest;
import com.erp.modules.sales.domain.dto.OfflineSyncResultDto.SaleResult;
import com.erp.modules.sales.domain.entity.PosOfflineReview;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.PosTill;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.enums.OfflineReviewKind;
import com.erp.modules.sales.domain.enums.OfflineReviewStatus;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.PosOfflinePeriodRepository;
import com.erp.modules.sales.repository.PosOfflineReviewRepository;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.PosTillRepository;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.modules.subscription.service.SubscriptionGate;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** ADR-0076: which review rows "Post sale" accepts, and what it does with the rest. */
class PosOfflinePostHeldSaleTest {

    private static final long COMPANY = 7L;
    private static final long BRANCH = 3L;
    private static final long TILL = 5L;
    private static final long SESSION = 11L;

    private final PosTillRepository tills = mock(PosTillRepository.class);
    private final PosSessionRepository sessions = mock(PosSessionRepository.class);
    private final PosOfflineReviewRepository reviews = mock(PosOfflineReviewRepository.class);
    private final SalesInvoiceRepository invoices = mock(SalesInvoiceRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final PosOfflineSaleIngestor ingestor = mock(PosOfflineSaleIngestor.class);
    private final LateOfflineSaleCashReclass cashReclass = mock(LateOfflineSaleCashReclass.class);
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    private PosOfflineSyncServiceImpl service;
    private PosSession session;
    private PosTill till;

    @BeforeEach
    void setUp() {
        service = new PosOfflineSyncServiceImpl(tills, sessions, reviews,
                mock(PosOfflinePeriodRepository.class), invoices, users, ingestor,
                mock(ScopeGuard.class), mock(AuditService.class), json,
                mock(SubscriptionGate.class), cashReclass,
                mock(com.erp.modules.products.repository.ProductRepository.class),
                mock(RestaurantOfflineOrders.class),
                mock(com.erp.platform.security.PermissionResolver.class));
        RequestContext.set(new RequestContext.Principal(42L, "manager", false, COMPANY, BRANCH,
                null, 1L));
        session = mock(PosSession.class);
        when(session.getId()).thenReturn(SESSION);
        when(session.getSessionNumber()).thenReturn("POS-0009");
        when(session.getStatus()).thenReturn(PosSessionStatus.CLOSED);
        when(session.getClosedAt()).thenReturn(Instant.now().minusSeconds(3600));
        when(sessions.findByCompanyIdAndId(COMPANY, SESSION)).thenReturn(Optional.of(session));
        till = mock(PosTill.class);
        when(tills.findByCompanyIdAndId(COMPANY, TILL)).thenReturn(Optional.of(till));
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void aFlaggedItem_isNotPostable() {
        PosOfflineReview flagged = PosOfflineReview.flagged(COMPANY, BRANCH, TILL, SESSION, 99L,
                "OFF-1", OfflineReviewKind.PRICE_DIFFERENCE, "Milk", 1L);
        when(reviews.findByUid("R1")).thenReturn(Optional.of(flagged));

        assertThatThrownBy(() -> service.postHeldSale("R1"))
                .isInstanceOf(ConflictException.class)
                .hasMessage(PosOfflineSyncServiceImpl.NOT_POSTABLE);
    }

    @Test
    void aHeldSaleWhoseShiftIsStillOpen_isNotPostable() {
        when(session.getStatus()).thenReturn(PosSessionStatus.OPEN);
        when(reviews.findByUid("R1")).thenReturn(Optional.of(held()));

        assertThatThrownBy(() -> service.postHeldSale("R1"))
                .isInstanceOf(ConflictException.class)
                .hasMessage(PosOfflineSyncServiceImpl.NOT_POSTABLE);
        verify(ingestor, never()).ingestIntoClosedShift(any(), any(), any());
    }

    @Test
    void anAcknowledgedHeldSale_isRefused() {
        PosOfflineReview done = held();
        done.acknowledge(1L, "seen");
        when(reviews.findByUid("R1")).thenReturn(Optional.of(done));

        assertThatThrownBy(() -> service.postHeldSale("R1"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already been dealt with");
    }

    @Test
    void anotherOfflineRuleFailingNow_refusesWithThatReason_andLeavesTheRowOpen() {
        PosOfflineReview row = held();
        when(reviews.findByUid("R1")).thenReturn(Optional.of(row));
        when(ingestor.ingestIntoClosedShift(eq(till), any(), eq(SESSION))).thenReturn(
                new PosOfflineSaleIngestor.IngestOutcome(null,
                        "Offline sales must be to the walk-in customer.", SESSION));

        assertThatThrownBy(() -> service.postHeldSale("R1"))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Offline sales must be to the walk-in customer.");
        assertThat(row.getStatus()).isEqualTo(OfflineReviewStatus.OPEN);
        verify(cashReclass, never()).reclass(any(), any());
    }

    @Test
    void posting_booksTheSale_movesItsCash_andAcknowledgesTheRow() {
        PosOfflineReview row = held();
        when(reviews.findByUid("R1")).thenReturn(Optional.of(row));
        when(ingestor.ingestIntoClosedShift(eq(till), any(), eq(SESSION))).thenReturn(
                new PosOfflineSaleIngestor.IngestOutcome(new SaleResult("OFF-1", "KEY", "POSTED",
                        "INVUID", "INV-0042", List.of(), null), null, null));
        SalesInvoice invoice = mock(SalesInvoice.class);
        when(invoice.getCompanyId()).thenReturn(COMPANY);
        when(invoice.getUid()).thenReturn("INVUID");
        when(invoice.getInvoiceNumber()).thenReturn("INV-0042");
        when(invoices.findByUid("INVUID")).thenReturn(Optional.of(invoice));
        when(cashReclass.reclass(session, invoice)).thenReturn(new LateOfflineSaleCashReclass.Result(
                new BigDecimal("11800"), new BigDecimal("11800"), BigDecimal.ZERO, "J1", false));

        var result = service.postHeldSale("R1");

        assertThat(result.invoiceNumber()).isEqualTo("INV-0042");
        assertThat(result.cashReclassAmount()).isEqualByComparingTo("11800");
        assertThat(row.getStatus()).isEqualTo(OfflineReviewStatus.ACKNOWLEDGED);
        assertThat(row.getAcknowledgeNote()).isEqualTo("Posted as INV-0042");
        assertThat(row.getSalesInvoiceId()).as("HELD rows keep no invoice (V114 CHECK)").isNull();
        assertThat(result.review().postable()).isFalse();
    }

    @Test
    void aSaleAnEarlierSyncAlreadyPosted_isAcknowledgedWithoutMovingCash() {
        PosOfflineReview row = held();
        when(reviews.findByUid("R1")).thenReturn(Optional.of(row));
        when(ingestor.ingestIntoClosedShift(eq(till), any(), eq(SESSION))).thenReturn(
                new PosOfflineSaleIngestor.IngestOutcome(new SaleResult("OFF-1", "KEY",
                        "ALREADY_POSTED", "INVUID", "INV-0042", List.of(), null), null, null));
        SalesInvoice invoice = mock(SalesInvoice.class);
        when(invoice.getCompanyId()).thenReturn(COMPANY);
        when(invoice.getInvoiceNumber()).thenReturn("INV-0042");
        when(invoices.findByUid("INVUID")).thenReturn(Optional.of(invoice));

        var result = service.postHeldSale("R1");

        assertThat(result.cashReclassAmount()).isEqualByComparingTo("0");
        assertThat(row.getStatus()).isEqualTo(OfflineReviewStatus.ACKNOWLEDGED);
        verify(cashReclass, never()).reclass(any(), any());
    }

    @Test
    void heldCash_isTheCashTenderLessChange() {
        var sale = sale(List.of(
                new OfflineSyncRequest.Tender(TenderType.CASH, new BigDecimal("20000"), null),
                new OfflineSyncRequest.Tender(TenderType.MOBILE_MONEY, new BigDecimal("1800"), "MP1")),
                new BigDecimal("11800"));
        assertThat(PosOfflineSyncServiceImpl.heldCash(sale))
                .as("20,000 cash + 1,800 mobile for 11,800: 10,000 change, 10,000 cash kept")
                .isEqualByComparingTo("10000");
        assertThat(PosOfflineSyncServiceImpl.heldCash(sale(List.of(
                new OfflineSyncRequest.Tender(TenderType.CARD, new BigDecimal("500"), "C1")),
                new BigDecimal("500")))).isEqualByComparingTo("0");
    }

    // ------------------------------------------------------------------------- helpers

    private PosOfflineReview held() {
        try {
            String asJson = json.writeValueAsString(sale(List.of(
                    new OfflineSyncRequest.Tender(TenderType.CASH, new BigDecimal("11800"), null)),
                    new BigDecimal("11800")));
            return PosOfflineReview.held(COMPANY, BRANCH, TILL, SESSION, "OFF-1",
                    "The shift this sale was rung in was already closed on the server.", asJson, 1L);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static OfflineSyncRequest.OfflineSale sale(List<OfflineSyncRequest.Tender> tenders,
                                                       BigDecimal gross) {
        return new OfflineSyncRequest.OfflineSale("KEY", "OFF-1", Instant.now().minusSeconds(7200),
                "SESSIONUID", null, 9L, "TZS",
                List.of(new OfflineSyncRequest.Line(1L, 2L, BigDecimal.ONE, gross, true)),
                tenders, gross, null, null);
    }
}
