package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.erp.modules.gl.domain.entity.JournalEntry;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.repository.JournalEntryRepository;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.enums.InvoiceStatus;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.platform.common.time.BusinessZone;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link SalesInvoiceServiceImpl}'s read-time resolution of
 * {@code SalesInvoiceDto.postedGlEntryUid} — the "View Journal" link parity fix mirroring AP's
 * {@code SupplierBillDto.postedGlEntryUid} (interview round-2 finance papercut).
 *
 * <p>Keyed on {@link JournalSourceType#SALES} + the invoice uid (the same (sourceType, sourceRef)
 * pair {@code GLPostingSafeInvoker.postSaleInNewTx} posts under, and {@code SaleVoidingHandler}
 * looks up to reverse). Only the enrichment path is exercised here; the rest of
 * {@link SalesInvoiceServiceImpl} is covered elsewhere (IT suite).
 */
@ExtendWith(MockitoExtension.class)
class SalesInvoiceServiceImplPostedGlEntryTest {

    @Mock SalesInvoiceRepository invoices;
    @Mock com.erp.modules.sales.repository.SalesInvoiceLineRepository lines;
    @Mock com.erp.modules.sales.repository.SalesInvoicePaymentRepository payments;
    @Mock com.erp.modules.sales.repository.TaxRateRepository taxRates;
    @Mock com.erp.modules.parties.repository.CustomerRepository customers;
    @Mock com.erp.modules.parties.repository.AgentRepository agents;
    @Mock com.erp.modules.products.repository.ProductRepository products;
    @Mock com.erp.modules.products.repository.UnitOfMeasureRepository units;
    @Mock com.erp.modules.products.repository.ProductPriceRepository prices;
    @Mock com.erp.modules.products.repository.ProductBulkPackRepository bulkPacks;
    @Mock com.erp.modules.iam.repository.CompanyRepository companies;
    @Mock SalesInvoiceCodeGenerator codeGen;
    @Mock InvoiceTotalsCalculator totalsCalc;
    @Mock ScopeGuard scopeGuard;
    @Mock com.erp.platform.audit.AuditService audit;
    @Mock com.erp.platform.events.OutboxPublisher outbox;
    @Mock com.erp.modules.routes.service.RouteService routeService;
    @Mock com.erp.modules.routes.repository.RouteRepository routeRepository;
    @Mock com.erp.modules.ar.service.ArBalanceService arBalanceService;
    @Mock com.erp.platform.security.PermissionResolver permissionResolver;
    @Mock com.erp.platform.common.money.FxDocumentConverter fxConverter;
    @Mock com.erp.modules.parties.repository.PaymentTermsRepository paymentTermsRepo;
    @Mock JournalEntryRepository journalEntries;
    // getByUid names the invoice's creator through this; null here would NPE every read.
    @Mock com.erp.modules.iam.service.UserLookupService userLookup;

    // Business dates are the company's dates (owner ruling 2026-10-10); EAT for every test company.
    @Spy CompanyCalendar calendar =
            CompanyCalendar.fixed(BusinessZone.DEFAULT, java.time.Clock.systemUTC());
    // ADR-0072: doVoidInvoice asks whether the sale has item returns; null would NPE every void.
    @Mock com.erp.modules.sales.repository.PosSaleReturnRepository posReturns;
    @Mock private SoldSerialService soldSerials;
    // ADR-0082: the real VAT rule over the mocked rates, for a VAT-registered company.
    @Mock com.erp.platform.common.tax.VatFacts vatFacts;
    @Mock LineVatPolicy lineVat;
    @Mock InvoiceBuyerSnapshot buyerSnapshot;
    // Offer savings are rounded to the currency's decimals (ADR-0086); a mock answers 0, as TZS does.
    @Mock com.erp.platform.common.money.CurrencyMinorUnits minorUnits;
    @InjectMocks SalesInvoiceServiceImpl service;

    @org.junit.jupiter.api.BeforeEach
    void useTheRealVatRule() {
        org.mockito.Mockito.lenient().when(vatFacts.registered(org.mockito.ArgumentMatchers.any()))
                .thenReturn(true);
        org.mockito.Mockito.lenient().when(lineVat.of(org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenAnswer(i -> new LineVatPolicy(taxRates, vatFacts)
                        .of(i.getArgument(0), i.getArgument(1), i.getArgument(2)));
    }

    private static final Long COMPANY_ID = 1L;
    private static final Long BRANCH_ID = 10L;
    private static final Long CUSTOMER_ID = 200L;
    private static final Long AGENT_ID = 300L;

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void getByUid_carriesMatchingJournalUid_whenInvoiceFinalised() {
        SalesInvoice inv = invoiceWithId(500L, "INVUID0000000000000000001",
                InvoiceStatus.FINALISED);
        when(invoices.findByUid(inv.getUid())).thenReturn(Optional.of(inv));

        JournalEntry entry = mock(JournalEntry.class);
        when(entry.getUid()).thenReturn("JEUID0000000000000000009");
        when(journalEntries.findByCompanyIdAndSourceTypeAndSourceRef(
                COMPANY_ID, JournalSourceType.SALES, inv.getUid()))
                .thenReturn(Optional.of(entry));

        SalesInvoiceDto dto = service.getByUid(inv.getUid());

        assertThat(dto.postedGlEntryUid()).isEqualTo("JEUID0000000000000000009");
    }

    @Test
    void getByUid_postedGlEntryUidNull_whenInvoiceIsDraft() {
        SalesInvoice inv = invoiceWithId(501L, "INVUID0000000000000000002",
                InvoiceStatus.DRAFT);
        when(invoices.findByUid(inv.getUid())).thenReturn(Optional.of(inv));

        SalesInvoiceDto dto = service.getByUid(inv.getUid());

        assertThat(dto.postedGlEntryUid()).isNull();
        // DRAFT invoices never have a posted journal — the repository must not even be queried.
        verifyNoInteractions(journalEntries);
    }

    @Test
    void getByUid_postedGlEntryUidNull_whenFinalisedButNoMatchingJournalFound() {
        SalesInvoice inv = invoiceWithId(502L, "INVUID0000000000000000003",
                InvoiceStatus.FINALISED);
        when(invoices.findByUid(inv.getUid())).thenReturn(Optional.of(inv));
        when(journalEntries.findByCompanyIdAndSourceTypeAndSourceRef(
                COMPANY_ID, JournalSourceType.SALES, inv.getUid()))
                .thenReturn(Optional.empty());

        SalesInvoiceDto dto = service.getByUid(inv.getUid());

        assertThat(dto.postedGlEntryUid()).isNull();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static SalesInvoice invoiceWithId(Long id, String uid, InvoiceStatus status) {
        SalesInvoice inv = new SalesInvoice(COMPANY_ID, BRANCH_ID, CUSTOMER_ID, AGENT_ID,
                "TZS", 1L);
        ReflectionTestUtils.setField(inv, "id", id);
        ReflectionTestUtils.setField(inv, "uid", uid);
        inv.setStatus(status);
        return inv;
    }
}
