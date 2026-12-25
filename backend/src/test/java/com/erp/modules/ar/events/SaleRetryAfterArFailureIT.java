package com.erp.modules.ar.events;

import static com.erp.support.TenantFixtures.inOrganisation;
import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.ar.domain.enums.ArInvoiceSource;
import com.erp.modules.ar.domain.enums.ArInvoiceStatus;
import com.erp.modules.ar.repository.ArInvoiceRepository;
import com.erp.modules.gl.repository.JournalEntryRepository;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.parties.domain.dto.CreateAgentRequest;
import com.erp.modules.parties.domain.dto.CreateCustomerRequest;
import com.erp.modules.parties.domain.enums.AgentKind;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.service.AgentService;
import com.erp.modules.parties.service.CustomerService;
import com.erp.modules.products.domain.dto.CreatePriceListRequest;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.CreateUnitOfMeasureRequest;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.service.PriceListService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.products.service.UnitOfMeasureService;
import com.erp.modules.sales.domain.dto.AddInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.AddPaymentRequest;
import com.erp.modules.sales.domain.dto.CreateSalesInvoiceRequest;
import com.erp.modules.sales.domain.dto.FinaliseInvoiceRequest;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.UpdateSalesSettingsRequest;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.service.SalesInvoiceService;
import com.erp.modules.sales.service.SalesSettingsService;
import com.erp.modules.sales.service.TaxRateSeeder;
import com.erp.platform.common.money.MoneyDto;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventDispatcher;
import com.erp.platform.events.DomainEventRepository;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import com.erp.modules.gl.domain.dto.GlPostingExceptionDto;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.GlPostingExceptionService;
import com.erp.modules.stock.repository.StockMovementRepository;
import com.erp.platform.events.DomainEventStatus;
import java.math.BigDecimal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Wave 0 integration defect: G-12 (the dispatcher rolls a failed attempt back and retries the whole
 * event) x G-14 (ArSalePostedHandler rethrows when the AR open item cannot be created).
 *
 * <p>The sales journal is posted by {@code GLPostingSafeInvoker} in its OWN REQUIRES_NEW
 * transaction, which commits; only the dispatch transaction (stock issue + idempotency markers)
 * rolls back. On the retry {@code SalesPostingHandler} therefore posts again, the partial unique
 * index {@code uq_journal_entry_sales_source} refuses the duplicate and the invoker recorded a
 * posting exception that could never be resolved. The safe posters are now idempotent by source.
 *
 * <p>Asserted after a first dispatch whose AR step fails and a second that succeeds: exactly one
 * SALES journal, no sales posting exception for the invoice, stock issued once, one AR open item, event
 * DISPATCHED.
 */
class SaleRetryAfterArFailureIT extends PostgresIntegrationTest {

    @SpyBean private ArOpenItemCreator openItemCreator;
    @Autowired private GlPostingExceptionService postingExceptions;
    @Autowired private StockMovementRepository stockMovements;
    @Autowired private SalesInvoiceService salesInvoiceService;
    @Autowired private TaxRateSeeder taxRateSeeder;
    @Autowired private SalesSettingsService salesSettingsService;
    @Autowired private CustomerService customerService;
    @Autowired private AgentService agentService;
    @Autowired private ProductService productService;
    @Autowired private PriceListService priceListService;
    @Autowired private UnitOfMeasureService unitService;
    @Autowired private DomainEventRepository domainEventRepository;
    @Autowired private DomainEventDispatcher dispatcher;
    @Autowired private ArInvoiceRepository arInvoices;
    @Autowired private JournalEntryRepository journalEntryRepo;
    @Autowired private ChartOfAccountService chartOfAccountService;
    @Autowired private FiscalCalendarService fiscalCalendarService;
    @Autowired private GlConfigService glConfigService;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;

    private Company company;
    private Branch branch;
    private Long rootId;

    // seeded party / product refs
    private String creditCustomerUid;  // CREDIT_ACCOUNT
    private String cashCustomerUid;    // CASH_WALK_IN
    private String agentUid;
    private String pcsUid;
    private String priceListUid;
    private String productUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();

        Organisation org = organisations.save(new Organisation("AR Handler IT Org"));
        company = companies.save(new Company(org, "ARIT", "AR Handler IT Co"));
        branch  = branches.save(new Branch(company, "ARIT1", "AR Handler IT Branch"));

        AppUser root = new AppUser("ar_root", passwordEncoder.encode("RootPass1!"), "AR Root");
        root.setRoot(true);
        root   = users.save(inOrganisation(root, org.getId()));
        rootId = root.getId();

        RequestContext.set(new RequestContext.Principal(
                rootId, "ar_root", true, company.getId(), branch.getId(), null));

        taxRateSeeder.seedDefaults(company.getId());

        // This suite is about AR open-item creation, not stock — its products are
        // never received. NegativeStockGuard now reads a missing sales_settings row as BLOCK
        // (fail-safe), so opt this company into backorder deliberately.
        salesSettingsService.update(new UpdateSalesSettingsRequest(
                company.getUid(), false, null, "TZS", true));

        pcsUid = unitService.create(
                new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces")).uid();
        priceListUid = priceListService.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();
        productUid = productService.create(new CreateProductRequest(
                company.getUid(), null, "AR Widget", null,
                ProductType.GOODS, true, true, pcsUid, null, VatStatus.STANDARD, null, null, null, null, null, null, null, null, null)).uid();
        productService.setPrice(productUid,
                new SetProductPriceRequest(priceListUid, new MoneyDto("1000", "TZS")));

        // Credit-account customer (creates AR open item)
        creditCustomerUid = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Credit Customer",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT, null, null, null)).uid();

        // Cash walk-in customer (no AR open item)
        cashCustomerUid = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Cash Customer",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CASH_WALK_IN, null, null, null)).uid();

        agentUid = agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "AR Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.EXTERNAL, null)).uid();

        // GL prerequisites
        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }


    @AfterEach
    void resetSpy() {
        Mockito.reset(openItemCreator);
    }

    @Test
    void arFailureThenRetry_postsOneJournal_noPostingException_stockOnce_arOnce() {
        SalesInvoiceDto invoice = finaliseInvoiceFor(creditCustomerUid);
        DomainEvent event = getSaleFinalisedEvent(invoice.uid());

        // Attempt 1: the AR open item cannot be created -> the whole dispatch rolls back.
        Mockito.doThrow(new IllegalStateException("simulated AR failure"))
                .when(openItemCreator).createOpenItemIfCredit(
                        Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        dispatcher.dispatchOne(event.getId());

        DomainEvent afterFailure = domainEventRepository.findById(event.getId()).orElseThrow();
        assertThat(afterFailure.getStatus()).isEqualTo(DomainEventStatus.PENDING);
        assertThat(afterFailure.getAttemptCount()).isEqualTo(1);
        // The sales journal committed in its own transaction and survives the rollback.
        assertThat(salesJournals(invoice.uid())).hasSize(1);
        assertThat(arInvoices.findAll().stream()
                .filter(i -> invoice.uid().equals(i.getSourceInvoiceUid()))).isEmpty();

        // Attempt 2 (the failure is gone): retried by the dispatcher.
        Mockito.reset(openItemCreator);
        dispatcher.dispatchOne(event.getId());

        assertThat(domainEventRepository.findById(event.getId()).orElseThrow().getStatus())
                .isEqualTo(DomainEventStatus.DISPATCHED);
        assertThat(salesJournals(invoice.uid()))
                .as("exactly one SALES journal for the invoice").hasSize(1);
        // The test product is never costed, so the G-11 "uncosted issue" flag (UNCOSTED_ISSUE) is the one
        // legitimate exception; it must be there exactly once (retry must not duplicate it).
        assertThat(postingExceptionsFor(invoice.uid()))
                .as("no sales posting exception (and no duplicate of any other)")
                .noneMatch(e -> "SALES".equals(e.sourceType()) || "SALE".equals(e.kind()))
                .extracting(GlPostingExceptionDto::kind).containsOnly("UNCOSTED_ISSUE").hasSize(1);
        assertThat(stockMovements.findAll().stream()
                .filter(m -> invoice.uid().equals(m.getSourceDocumentUid())))
                .as("stock issued once").hasSize(1);
        assertThat(arInvoices.findAll().stream()
                .filter(i -> invoice.uid().equals(i.getSourceInvoiceUid())))
                .as("AR open item created once").hasSize(1);
    }

    private java.util.List<com.erp.modules.gl.domain.entity.JournalEntry> salesJournals(
            String invoiceUid) {
        return journalEntryRepo.findAll().stream()
                .filter(e -> e.getSourceType() == JournalSourceType.SALES
                        && invoiceUid.equals(e.getSourceRef()))
                .toList();
    }

    private java.util.List<GlPostingExceptionDto> postingExceptionsFor(String invoiceUid) {
        return postingExceptions.list(company.getId(), null, null, null, true,
                        PageRequest.of(0, 50)).getContent().stream()
                .filter(e -> invoiceUid.equals(e.sourceRef()))
                .toList();
    }

    /**
     * Creates, lines, and finalises a sales invoice for the given customer.
     * For CREDIT_ACCOUNT customers: no payment required; outstanding = gross = 1180 TZS.
     * For CASH_WALK_IN customers: full payment tendered (1180 TZS).
     * Price 1000 TZS STANDARD → gross = 1180 TZS.
     */
    private SalesInvoiceDto finaliseInvoiceFor(String customerUid) {
        SalesInvoiceDto draft = salesInvoiceService.create(
                new CreateSalesInvoiceRequest(company.getUid(), customerUid, agentUid, "TZS", null, null));
        salesInvoiceService.addLine(draft.uid(),
                new AddInvoiceLineRequest(productUid, pcsUid, new BigDecimal("1"), null, null));
        // Credit-account customers don't need paid-in-full (ADR-0014 D-10); cash customers do.
        boolean isCash = cashCustomerUid.equals(customerUid);
        if (isCash) {
            salesInvoiceService.addPayment(draft.uid(),
                    new AddPaymentRequest(TenderType.CASH, new BigDecimal("1180"), "TZS", null));
        }
        salesInvoiceService.finalise(draft.uid(), new FinaliseInvoiceRequest());
        return salesInvoiceService.getByUid(draft.uid());
    }

    private DomainEvent getSaleFinalisedEvent(String invoiceUid) {
        return domainEventRepository.findAll().stream()
                .filter(e -> DomainEventType.SALE_FINALISED.equals(e.getEventType())
                          && invoiceUid.equals(e.getAggregateUid()))
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "No SALE.FINALISED event found for invoice uid=" + invoiceUid));
    }
}
