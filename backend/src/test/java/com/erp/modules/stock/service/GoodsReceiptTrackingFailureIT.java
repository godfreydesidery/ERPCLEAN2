package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.gl.domain.dto.GlPostingExceptionDto;
import com.erp.modules.gl.domain.dto.GlPostingRepostResultDto;
import com.erp.modules.gl.domain.entity.GlConfig;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.repository.GlConfigRepository;
import com.erp.modules.gl.repository.JournalEntryRepository;
import com.erp.modules.gl.repository.JournalLineRepository;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.gl.service.GlPostingExceptionService;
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
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.service.PriceListService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.products.service.UnitOfMeasureService;
import com.erp.modules.sales.domain.dto.AddInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.CreateSalesInvoiceRequest;
import com.erp.modules.sales.domain.dto.FinaliseInvoiceRequest;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.service.SalesInvoiceService;
import com.erp.modules.sales.service.TaxRateSeeder;
import com.erp.modules.stock.domain.dto.StockReceivedPayload;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.repository.StockBatchRepository;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.money.MoneyDto;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventDispatcher;
import com.erp.platform.events.DomainEventRepository;
import com.erp.platform.events.DomainEventStatus;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * G-12: a lot (batch) write that fails must not undo the goods receipt. The write runs in its own
 * transaction with an idempotency marker; the receipt's stock stands, the event is dispatched on the first attempt, and the
 * failed write is listed on GL Posting Exceptions (TRACKING_WRITE).
 */
class GoodsReceiptTrackingFailureIT extends PostgresIntegrationTest {

    @Autowired private OrganisationRepository  organisations;
    @Autowired private CompanyRepository       companies;
    @Autowired private BranchRepository        branches;
    @Autowired private AppUserRepository       users;
    @Autowired private PasswordEncoder         passwordEncoder;
    @Autowired private IamTestData             testData;

    @Autowired private ChartOfAccountService   chartOfAccountService;
    @Autowired private FiscalCalendarService   fiscalCalendarService;
    @Autowired private GlConfigService         glConfigService;
    @Autowired private GlConfigRepository      glConfigRepo;
    @Autowired private JournalLineRepository   journalLines;
    @Autowired private JournalEntryRepository  journalEntries;
    @Autowired private GlPostingExceptionService postingExceptions;
    @Autowired private InventoryGlSeeder       invGlSeeder;

    @Autowired private StockOnHandRepository   stockOnHandRepo;
    @Autowired private StockBatchRepository    batchRepo;
    @Autowired private StockLocationSeeder     locationSeeder;
    @Autowired private ProductService          productService;
    @Autowired private PriceListService        priceListService;
    @Autowired private UnitOfMeasureService    unitService;
    @Autowired private CustomerService         customerService;
    @Autowired private AgentService            agentService;
    @Autowired private SalesInvoiceService     salesInvoiceService;
    @Autowired private TaxRateSeeder           taxRateSeeder;

    @Autowired private DomainEventRepository   domainEventRepo;
    @Autowired private DomainEventDispatcher   dispatcher;
    @Autowired private OutboxPublisher         outboxPublisher;
    @Autowired private TransactionTemplate     txTemplate;

    private Company company;
    private Branch  branch;
    private Long    rootId;
    private String  pcsUid;
    private String  priceListUid;
    private String  customerUid;
    private String  agentUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();

        Organisation org = organisations.save(new Organisation("TrackFail IT Org"));
        company = companies.save(new Company(org, "TRKF", "TrackFail IT Co"));
        branch  = branches.save(new Branch(company, "TRKF1", "TrackFail IT Branch"));

        AppUser root = new AppUser("trkf_root", passwordEncoder.encode("Trkf@Root1!x"), "TRKF Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        rootId = users.save(root).getId();
        setCtx();

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        invGlSeeder.seedDefaults(company.getId());     // 2150 GRNI + 5160 STOCK_ADJUSTMENT
        taxRateSeeder.seedDefaults(company.getId());
        locationSeeder.seedDefaults(company.getId(), branch.getId(), branch.getCode());

        pcsUid = unitService.create(
                new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces")).uid();
        priceListUid = priceListService.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();
        customerUid = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "TRKF Customer",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT, null, null, null)).uid();
        agentUid = agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "TRKF Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.EXTERNAL, null)).uid();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    // =========================================================================
    // Lot write failure
    // =========================================================================

    @Test
    void lotWriteFailure_leavesTheReceiptIntact_andListsTheFailedWrite() {
        ProductDto product = stockableProduct("Lot-Fail-Widget");
        String tooLong = "L".repeat(100);   // stock_batches.lot_number is VARCHAR(60)

        Long eventId = publishReceiptEvent("RCPT-TRKF-001", product,
                new BigDecimal("10"), new BigDecimal("500.00"), 1L, tooLong);
        dispatcher.dispatchOne(eventId);

        DomainEvent event = domainEventRepo.findById(eventId).orElseThrow();
        assertThat(event.getStatus()).isEqualTo(DomainEventStatus.DISPATCHED);
        assertThat(event.getAttemptCount()).as("the receipt is not retried").isZero();

        StockOnHand soh = requireSoh(product.id());
        assertThat(soh.getQuantity()).isEqualByComparingTo("10");
        assertThat(soh.getOnHandValue()).isEqualByComparingTo("5000");
        assertThat(journalEntries.countByCompanyIdAndSourceTypeAndSourceRef(
                company.getId(), JournalSourceType.STOCK_RECEIPT, "RCPT-TRKF-001"))
                .as("the receipt's ledger entry stands").isEqualTo(1);
        assertThat(batchRepo.findAll().stream()
                .filter(b -> b.getProductId().equals(product.id()))).isEmpty();

        GlPostingExceptionDto ex = singleOpenException("TRACKING_WRITE");
        assertThat(ex.sourceRef()).isEqualTo("RCPT-TRKF-001");
        assertThat(ex.reason()).contains("lot").doesNotContain("value too long");

        // Re-posting repeats the same write; it still cannot succeed, so it stays open.
        assertThatThrownBy(() -> postingExceptions.repost(company.getId(), ex.uid(), null))
                .isInstanceOf(ConflictException.class);
        singleOpenException("TRACKING_WRITE");
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private void setCtx() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "trkf_root", true, company.getId(), branch.getId(), null));
    }

    private ProductDto stockableProduct(String name) {
        setCtx();
        ProductDto p = productService.create(new CreateProductRequest(
                company.getUid(), null, name, null,
                ProductType.GOODS, true, true, pcsUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null));
        productService.setPrice(p.uid(),
                new SetProductPriceRequest(priceListUid, new MoneyDto("1000", "TZS")));
        return p;
    }

    private SalesInvoiceDto makeSaleInvoice(String productUid, BigDecimal qty) {
        setCtx();
        SalesInvoiceDto draft = salesInvoiceService.create(new CreateSalesInvoiceRequest(
                company.getUid(), customerUid, agentUid, "TZS", null, null));
        salesInvoiceService.addLine(draft.uid(),
                new AddInvoiceLineRequest(productUid, pcsUid, qty, null, null));
        return draft;
    }

    private Long publishReceiptEvent(String receiptUid, ProductDto product,
                                     BigDecimal qty, BigDecimal cost, Long aggId,
                                     String lot) {
        StockReceivedPayload payload = new StockReceivedPayload(
                receiptUid, company.getId(), branch.getId(), Instant.now(),
                List.of(new StockReceivedPayload.LineItem(
                        product.id(), product.uid(), null, qty, cost,
                        lot, null, null, List.of())));
        txTemplate.execute(s -> {
            outboxPublisher.publish(DomainEventType.STOCK_RECEIVED,
                    DomainEventType.AGG_GOODS_RECEIPT, aggId, receiptUid,
                    company.getId(), branch.getId(), payload);
            return null;
        });
        return pendingEvent(DomainEventType.STOCK_RECEIVED);
    }

    private Long pendingEvent(String eventType) {
        return domainEventRepo.findAll().stream()
                .filter(e -> eventType.equals(e.getEventType()))
                .filter(e -> DomainEventStatus.PENDING == e.getStatus())
                .reduce((a, b) -> b)
                .map(DomainEvent::getId)
                .orElseThrow(() -> new AssertionError("No PENDING event of type: " + eventType));
    }

    /** Removes a posting-role mapping (a setup gap) and returns the account it pointed to. */
    private Long unmap(GlConfigKey key) {
        return txTemplate.execute(s -> {
            GlConfig config = glConfigRepo.findByCompanyIdAndConfigKey(company.getId(), key)
                    .orElseThrow();
            Long accountId = config.getAccountId();
            glConfigRepo.delete(config);
            return accountId;
        });
    }

    private void remap(GlConfigKey key, Long accountId) {
        txTemplate.executeWithoutResult(s ->
                glConfigRepo.save(new GlConfig(company.getId(), key, accountId, rootId)));
    }

    private GlPostingExceptionDto singleOpenException(String kind) {
        setCtx();
        List<GlPostingExceptionDto> open = postingExceptions.list(company.getId(), null, null, null,
                false, PageRequest.of(0, 20)).getContent().stream()
                .filter(e -> kind.equals(e.kind()))
                .toList();
        assertThat(open).as("one open %s posting exception", kind).hasSize(1);
        return open.get(0);
    }

    private StockOnHand requireSoh(Long productId) {
        return stockOnHandRepo
                .findByCompanyIdAndBranchIdAndProductId(company.getId(), branch.getId(), productId)
                .orElseThrow(() -> new AssertionError("No on-hand row for productId=" + productId));
    }

    private BigDecimal balance(GlConfigKey key) {
        Long accountId = glConfigRepo.findByCompanyIdAndConfigKey(company.getId(), key)
                .orElseThrow().getAccountId();
        BigDecimal b = journalLines.accountBalance(company.getId(), accountId);
        return b != null ? b : BigDecimal.ZERO;
    }
}
