package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.cashbank.domain.dto.CreateCashBankAccountRequest;
import com.erp.modules.cashbank.domain.enums.CashBankAccountType;
import com.erp.modules.cashbank.service.CashBankAccountService;
import com.erp.modules.gl.repository.ChartOfAccountRepository;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.domain.entity.UserBranch;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.iam.repository.UserBranchRepository;
import com.erp.modules.parties.domain.dto.CreateAgentRequest;
import com.erp.modules.parties.domain.dto.CreateCustomerRequest;
import com.erp.modules.parties.domain.enums.AgentKind;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.service.AgentService;
import com.erp.modules.parties.service.CustomerService;
import com.erp.modules.products.domain.dto.CreatePriceListRequest;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.CreatePromotionRequest;
import com.erp.modules.products.domain.dto.CreateUnitOfMeasureRequest;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.PromotionDto;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.PromotionEffect;
import com.erp.modules.products.domain.enums.PromotionTarget;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.service.PriceListService;
import com.erp.modules.products.service.PricingRuleService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.products.service.UnitOfMeasureService;
import com.erp.modules.sales.domain.dto.AddInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.BillDiscountRequest;
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.CreateSalesInvoiceRequest;
import com.erp.modules.sales.domain.dto.FinaliseInvoiceRequest;
import com.erp.modules.sales.domain.dto.OffersReportDto;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PosExchangeDto;
import com.erp.modules.sales.domain.dto.PosExchangeRequest;
import com.erp.modules.sales.domain.dto.PosQuoteDto;
import com.erp.modules.sales.domain.dto.PosQuoteRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosSaleReturnDto;
import com.erp.modules.sales.domain.dto.PosSaleReturnRequest;
import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceLineDto;
import com.erp.modules.sales.domain.dto.UpdateSalesSettingsRequest;
import com.erp.modules.sales.domain.enums.BelowCostAction;
import com.erp.modules.sales.domain.enums.BillDiscountReason;
import com.erp.modules.sales.domain.enums.DiscountApprovalAction;
import com.erp.modules.sales.domain.enums.TenderType;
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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ADR-0086: offers and the bill discount on the real sale path, rung by an ordinary cashier. Listed
 * prices are without VAT (18% on top) unless a test says otherwise.
 */
class OfferSaleIT extends PostgresIntegrationTest {

    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private UserBranchRepository userBranches;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;
    @Autowired private ChartOfAccountService chartOfAccountService;
    @Autowired private ChartOfAccountRepository chartOfAccountRepo;
    @Autowired private FiscalCalendarService fiscalCalendarService;
    @Autowired private GlConfigService glConfigService;
    @Autowired private TaxRateSeeder taxRateSeeder;
    @Autowired private CashBankAccountService cashBankAccountService;
    @Autowired private UnitOfMeasureService unitService;
    @Autowired private PriceListService priceListService;
    @Autowired private ProductService productService;
    @Autowired private PricingRuleService pricingRules;
    @Autowired private AgentService agentService;
    @Autowired private CustomerService customerService;
    @Autowired private PosTillService tillService;
    @Autowired private PosSessionService sessionService;
    @Autowired private PosSaleService saleService;
    @Autowired private PosQuoteService quoteService;
    @Autowired private PosSaleReturnService returnService;
    @Autowired private PosExchangeService exchangeService;
    @Autowired private SalesInvoiceService invoiceService;
    @Autowired private SalesSettingsService salesSettingsService;
    @Autowired private DomainEventRepository domainEventRepo;
    @Autowired private DomainEventDispatcher dispatcher;
    @Autowired private OutboxPublisher outboxPublisher;
    @Autowired private TransactionTemplate txTemplate;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private OffersReportQuery offersReport;
    @Autowired private PosOfflineSyncService offlineService;
    @Autowired private CashierExceptionsReportQuery cashierExceptions;

    private Company company;
    private Branch branch;
    private Long rootId;
    private Long cashierId;
    private Long customerId;
    private String customerUid;
    private Long unitId;
    private String unitUid;
    private String priceListUid;
    private String sessionUid;
    private String tillUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        Organisation org = organisations.save(new Organisation("Offer Sale Org"));
        company = companies.save(new Company(org, "OFFSALE", "Offer Sale Co"));
        branch = branches.save(new Branch(company, "OF1", "Offer Branch"));
        AppUser root = new AppUser("offer_root", passwordEncoder.encode("R00t!Pass1"), "Offer Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        rootId = users.save(root).getId();
        asRoot();

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        taxRateSeeder.seedDefaults(company.getId());
        String cashGlUid = chartOfAccountRepo
                .findByCompanyIdAndAccountCode(company.getId(), "1000")
                .or(() -> chartOfAccountRepo.findByCompanyIdAndAccountCode(company.getId(), "1100"))
                .orElseThrow().getUid();
        cashBankAccountService.create(new CreateCashBankAccountRequest(company.getUid(), null,
                "POS Cash", CashBankAccountType.CASH, null, null, null, cashGlUid, true));
        var unit = unitService.create(
                new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces"));
        unitId = unit.id();
        unitUid = unit.uid();
        priceListUid = priceListService.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();

        AppUser cashier = new AppUser("offer_cashier", passwordEncoder.encode("C@sh1Pass"), "Cashier");
        cashier.setOrganisationId(org.getId());
        cashierId = users.save(cashier).getId();
        userBranches.save(new UserBranch(cashierId, branch, rootId));
        agentService.create(new CreateAgentRequest(company.getId(), PartyType.INDIVIDUAL,
                "Cashier Agent", null, null, null, null, null, null, null, null, null, null, null,
                null, AgentKind.INTERNAL, cashierId));
        var customer = customerService.create(new CreateCustomerRequest(company.getId(),
                PartyType.INDIVIDUAL, "Walk-In Customer", null, null, null, null, null, null, null,
                null, null, null, null, null, CustomerKind.CASH_WALK_IN, null, null, null));
        customerId = customer.id();
        customerUid = customer.uid();
        PosTillDto till = tillService.createTill(new CreatePosTillRequest(
                company.getUid(), branch.getId(), "Till 1", null));
        tillUid = till.uid();
        asCashier();
        sessionUid = sessionService.openSession(
                new OpenSessionRequest(tillUid, BigDecimal.ZERO)).uid();
        asRoot();
        settings(BelowCostAction.OFF, DiscountApprovalAction.OFF, null, true);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void aClientWithoutOffersVersion_paysTodaysPrice_withOffersRunning() {
        ProductDto soap = stocked("Soap", "1000", "500");
        offer("TEN", soap, PromotionEffect.PERCENT_DISCOUNT, "10", null, null, null, false);
        asCashier();

        SalesInvoiceDto old = saleService.processSale(null, sale(List.of(line(soap, "3")), null,
                null, null));
        SalesInvoiceDto offered = saleService.processSale(null, sale(List.of(line(soap, "3")), 1,
                null, null));

        assertThat(old.grossTotalAmount()).isEqualByComparingTo("3540");
        assertThat(old.offerSavingAmount()).isEqualByComparingTo("0");
        assertThat(offered.grossTotalAmount()).isEqualByComparingTo("3186");
        assertThat(offered.offerSavingAmount()).isEqualByComparingTo("354");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void quoteSaleReceiptAndJournal_agreeToTheShilling_overRandomBaskets(boolean vatInclusive) {
        jdbc.update("UPDATE price_lists SET price_includes_vat = ?", vatInclusive);
        ProductDto a = stocked("Item A", "1275", "300");
        ProductDto b = stocked("Item B", "333", "100");
        ProductDto c = stocked("Item C", "990", "200");
        offer("B2G1", a, PromotionEffect.BUY_X_GET_Y, "100", "2", "1", null, false);
        offer("PCT", b, PromotionEffect.PERCENT_DISCOUNT, "7.5", null, null, null, false);
        List<ProductDto> goods = List.of(a, b, c);
        Random random = new Random(495);
        asCashier();

        for (int run = 0; run < 8; run++) {
            List<PosSaleRequest.LineItem> lines = new ArrayList<>();
            for (int i = 0; i < 1 + random.nextInt(3); i++) {
                lines.add(line(goods.get(random.nextInt(3)), String.valueOf(1 + random.nextInt(6))));
            }
            BillDiscountRequest bill = run % 2 == 0 ? null : new BillDiscountRequest(
                    BigDecimal.valueOf(1 + random.nextInt(20)), null, BillDiscountReason.ROUNDING,
                    null);
            PosQuoteDto quote = quoteService.quote(new PosQuoteRequest(
                    sessionUid, customerId, "TZS", lines, bill));

            SalesInvoiceDto sold = saleService.processSale(null,
                    sale(lines, 1, quote.gross(), bill));

            assertThat(sold.grossTotalAmount()).isEqualByComparingTo(quote.gross());
            assertThat(sold.offerSavingAmount()).isEqualByComparingTo(quote.offerSaving());
            List<SalesInvoiceLineDto> receipt = invoiceService.listLines(sold.uid());
            assertThat(receipt.stream().map(SalesInvoiceLineDto::grossAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add))
                    .isEqualByComparingTo(quote.gross());
            dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED, sold.uid()));
            assertThat(journalDebits(sold.uid())).isEqualByComparingTo(quote.gross());
        }
    }

    @Test
    void aTotalThatNoLongerStands_isRefused_andNothingIsRecorded() {
        ProductDto soap = stocked("Soap", "1000", "500");
        asCashier();

        assertThatThrownBy(() -> saleService.processSale(null,
                sale(List.of(line(soap, "1")), 1, new BigDecimal("900"), null)))
                .isInstanceOfSatisfying(PosSaleFlowException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo("PRICE_CHANGED"));
        assertThat(count("sales_invoices")).isZero();
    }

    @Test
    void theBillDiscount_needsTheSwitch_andAnswersToTheDiscountLimit() {
        ProductDto soap = stocked("Soap", "1000", "500");
        BillDiscountRequest half = new BillDiscountRequest(
                new BigDecimal("50"), null, BillDiscountReason.DAMAGED, null);
        settings(BelowCostAction.OFF, DiscountApprovalAction.APPROVE, "10", true);
        asCashier();
        assertThatThrownBy(() -> saleService.processSale(null,
                sale(List.of(line(soap, "2")), 1, null, half)))
                .hasMessageContaining("The discount on the bill")
                .isInstanceOfSatisfying(PosSaleFlowException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo("DISCOUNT_APPROVAL_REQUIRED"));

        asRoot();
        settings(BelowCostAction.OFF, DiscountApprovalAction.OFF, null, false);
        asCashier();
        assertThatThrownBy(() -> saleService.processSale(null,
                sale(List.of(line(soap, "2")), 1, null, half)))
                .isInstanceOfSatisfying(PosSaleFlowException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo("OFFERS_OFF"));
    }

    @Test
    void buyTwoGetOne_returnedOneAtATime_refundsExactlyWhatWasPaid() {
        ProductDto soap = stocked("Soap", "1000", "500");
        offer("B2G1", soap, PromotionEffect.BUY_X_GET_Y, "100", "2", "1", null, false);
        asCashier();
        SalesInvoiceDto sold = saleService.processSale(null,
                sale(List.of(line(soap, "3")), 1, null, null));
        assertThat(sold.grossTotalAmount()).isEqualByComparingTo("2360");
        String lineUid = invoiceService.listLines(sold.uid()).get(0).uid();

        asRoot();
        BigDecimal refunded = BigDecimal.ZERO;
        for (int i = 0; i < 3; i++) {
            PosSaleReturnDto back = returnService.returnItems(sold.uid(), "back-" + i,
                    new PosSaleReturnRequest("changed their mind", null,
                            List.of(new PosSaleReturnRequest.LineDto(lineUid, BigDecimal.ONE))));
            assertThat(back.grossAmount()).isBetween(new BigDecimal("786"), new BigDecimal("788"));
            refunded = refunded.add(back.grossAmount());
        }
        assertThat(refunded).isEqualByComparingTo("2360");
    }

    @Test
    void theLastUseOfALimitedOffer_goesToOneOfTwoTills() throws Exception {
        ProductDto soap = stocked("Soap", "1000", "500");
        offer("ONCE", soap, PromotionEffect.PERCENT_DISCOUNT, "10", null, null, 1, false);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService tills = Executors.newFixedThreadPool(2);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                results.add(tills.submit(() -> {
                    asCashier();
                    try {
                        start.await();
                        saleService.processSale(null, sale(List.of(line(soap, "1")), 1,
                                new BigDecimal("1062"), null));
                        return true;
                    } catch (PosSaleFlowException refused) {
                        assertThat(refused.getErrorCode()).isEqualTo("PRICE_CHANGED");
                        return false;
                    } finally {
                        RequestContext.clear();
                    }
                }));
            }
            start.countDown();
            List<Boolean> sold = new ArrayList<>();
            for (Future<Boolean> result : results) {
                sold.add(result.get(60, TimeUnit.SECONDS));
            }
            assertThat(sold).containsExactlyInAnyOrder(true, false);
        } finally {
            tills.shutdownNow();
        }
        assertThat(count("promotion_usages")).isEqualTo(1);
    }

    @Test
    void reversingTheSale_givesTheUseBack() {
        ProductDto soap = stocked("Soap", "1000", "500");
        offer("ONCE", soap, PromotionEffect.PERCENT_DISCOUNT, "10", null, null, 1, false);
        asCashier();
        SalesInvoiceDto first = saleService.processSale(null,
                sale(List.of(line(soap, "1")), 1, new BigDecimal("1062"), null));
        asRoot();
        saleService.reverseSale(first.uid(), "wrong item");
        asCashier();

        SalesInvoiceDto second = saleService.processSale(null,
                sale(List.of(line(soap, "1")), 1, null, null));

        assertThat(second.grossTotalAmount()).isEqualByComparingTo("1062");
    }

    @Test
    void aNameUsedByAStoppedOffer_isRefusedWithAClearMessage() {
        ProductDto soap = stocked("Soap", "1180", "900");
        pricingRules.deactivatePromotion(offer("Soap Week", soap,
                PromotionEffect.PERCENT_DISCOUNT, "10", null, null, null, false).uid());

        assertThatThrownBy(() -> offer("SOAP week", soap, PromotionEffect.PERCENT_DISCOUNT, "10",
                null, null, null, false))
                .hasMessageContaining("name already exists");
    }

    @Test
    void theBelowCostWarning_isGiven_whenTheOwnerWorksInAnotherBranch() {
        ProductDto soap = stocked("Soap", "1180", "900");
        ProductDto rice = stocked("Rice", "1180", "100");
        Branch office = branches.save(new Branch(company, "OF2", "Head Office"));
        RequestContext.set(new RequestContext.Principal(
                rootId, "offer_root", true, company.getId(), office.getId(), null));

        assertThat(offer("LOSS", soap, PromotionEffect.PERCENT_DISCOUNT, "30", null, null, null, false)
                .belowCostItems()).singleElement()
                .satisfies(i -> assertThat(i.productUid()).isEqualTo(soap.uid()));
        assertThat(offer("FINE", rice, PromotionEffect.PERCENT_DISCOUNT, "30", null, null, null, false)
                .belowCostItems()).isEmpty();
    }

    @Test
    void anAllowedBelowCostOffer_passesBlock_butNotWithADiscountOnTop() {
        ProductDto soap = stocked("Soap", "1180", "900");
        offer("LOSS", soap, PromotionEffect.PERCENT_DISCOUNT, "30", null, null, null, true);
        settings(BelowCostAction.BLOCK, DiscountApprovalAction.OFF, null, true);
        asCashier();

        SalesInvoiceDto sold = saleService.processSale(null,
                sale(List.of(line(soap, "1")), 1, null, null));
        assertThat(sold.grossTotalAmount()).isEqualByComparingTo("975");

        assertThatThrownBy(() -> saleService.processSale(null, sale(List.of(
                new PosSaleRequest.LineItem(soap.id(), unitId, BigDecimal.ONE, null,
                        new BigDecimal("10"))), 1, null, null)))
                .isInstanceOf(PosSaleFlowException.class);
    }

    @Test
    void aCounterInvoice_repricesAsItChanges_andNeverFinalisesAtAnUnseenTotal() {
        ProductDto soap = stocked("Soap", "1000", "500");
        PromotionDto ten = offer("TEN", soap, PromotionEffect.PERCENT_DISCOUNT, "10", null, null,
                null, false);
        String invoiceUid = invoiceService.create(new CreateSalesInvoiceRequest(company.getUid(),
                customerUid, null, "TZS", null, null)).uid();
        invoiceService.addLine(invoiceUid, new AddInvoiceLineRequest(soap.uid(), unitUid,
                new BigDecimal("2"), null, null, null, null, null, null, null, null));
        assertThat(invoiceService.getByUid(invoiceUid).grossTotalAmount())
                .isEqualByComparingTo("2124");

        pricingRules.deactivatePromotion(ten.uid());

        assertThatThrownBy(() -> invoiceService.finalise(invoiceUid, new FinaliseInvoiceRequest()))
                .hasMessageContaining("Refresh offers");
        assertThat(invoiceService.refreshOffers(invoiceUid).grossTotalAmount())
                .isEqualByComparingTo("2360");
    }

    @Test
    void theOffersReport_isNetOfReturns_andAnOfferIsNotACashierDiscount() {
        ProductDto soap = stocked("Soap", "1000", "500");
        offer("TEN", soap, PromotionEffect.PERCENT_DISCOUNT, "10", null, null, null, false);
        asCashier();
        SalesInvoiceDto sold = saleService.processSale(null,
                sale(List.of(line(soap, "4")), 1, null, null));
        asRoot();
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED, sold.uid()));
        String lineUid = invoiceService.listLines(sold.uid()).get(0).uid();
        PosSaleReturnDto back = returnService.returnItems(sold.uid(), "back",
                new PosSaleReturnRequest("changed their mind", null,
                        List.of(new PosSaleReturnRequest.LineDto(lineUid, BigDecimal.ONE))));
        dispatcher.dispatchOne(pendingEvent(DomainEventType.POS_SALE_RETURNED, back.uid()));
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Dar_es_Salaam"));

        OffersReportDto report =
                offersReport.report(company.getId(), today, today, null, true);

        assertThat(report.rows()).hasSize(1);
        assertThat(report.rows().get(0).timesUsed()).isEqualTo(1);
        assertThat(report.rows().get(0).quantity()).isEqualByComparingTo("3");
        assertThat(report.totalSaving()).isEqualByComparingTo("354");
        assertThat(report.totalSales()).isEqualByComparingTo("2700");
        assertThat(report.totalCost()).isEqualByComparingTo("1500");
        assertThat(report.totalMargin()).isEqualByComparingTo("1200");
        assertThat(offersReport.report(company.getId(), today, today, null, false).totalCost())
                .isNull();
        assertThat(cashierExceptions.report(company.getId(), today, today, null, null)
                .events())
                .noneMatch(e -> "DISCOUNT".equals(e.type()));
    }

    @Test
    void anOfflineOfferSale_syncedAfterTheOfferEnded_isNotFlagged() {
        ProductDto soap = stocked("Soap", "1000", "500");
        PromotionDto ten = offer("TEN", soap, PromotionEffect.PERCENT_DISCOUNT, "10", null, null,
                null, false);
        tillService.setOfflineAllowed(tillUid, true);
        assertThat(quoteService.offlineOffers(company.getId()).offers()).hasSize(1);
        OfflineSyncRequest.OfflineSale rang = new OfflineSyncRequest.OfflineSale(
                "offline-1", "OFF-1", Instant.now(), sessionUid, null, customerId, "TZS",
                List.of(new OfflineSyncRequest.Line(soap.id(), unitId, new BigDecimal("2"),
                        new BigDecimal("1000"), false, null, null, ten.uid(),
                        new BigDecimal("200"))),
                List.of(new OfflineSyncRequest.Tender(TenderType.CASH, new BigDecimal("2124"),
                        null)),
                new BigDecimal("2124"), null, null);
        pricingRules.deactivatePromotion(ten.uid());
        asCashier();

        var synced = offlineService.sync(
                new OfflineSyncRequest(tillUid, List.of(), List.of(rang), List.of())).sales().get(0);

        assertThat(synced.status()).isEqualTo("POSTED");
        assertThat(synced.flags()).isEmpty();
        SalesInvoiceDto posted = invoiceService.getByUid(synced.invoiceUid());
        assertThat(posted.grossTotalAmount()).isEqualByComparingTo("2124");
        assertThat(posted.offerSavingAmount()).isEqualByComparingTo("236");
    }

    @Test
    void aPendingSaleSentAgain_afterItsQuoteRanOut_answersWithTheSaleThatWentThrough() {
        ProductDto soap = stocked("Soap", "1000", "500");
        PromotionDto ten = offer("TEN", soap, PromotionEffect.PERCENT_DISCOUNT, "10", null, null,
                null, false);
        asCashier();
        SalesInvoiceDto first = saleService.processTillSale("pending-1",
                sale(List.of(line(soap, "1")), 1, new BigDecimal("1062"), null));
        asRoot();
        pricingRules.deactivatePromotion(ten.uid());
        asCashier();
        PosSaleRequest late = new PosSaleRequest(sessionUid, customerId, null, "TZS",
                List.of(line(soap, "1")), null, null, null, null, null, null, null, null, null,
                null, null, 1, new BigDecimal("1062"), Instant.now().minusSeconds(3600), null, null);

        SalesInvoiceDto again = saleService.processTillSale("pending-1", late);

        assertThat(again.uid()).isEqualTo(first.uid());
        assertThatThrownBy(() -> saleService.processTillSale("pending-2", late))
                .isInstanceOfSatisfying(PosSaleFlowException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo("PRICE_CHANGED"));
        assertThat(count("sales_invoices")).isEqualTo(1);
    }

    @Test
    void anExchange_chargesTheOfferPriceTheTillShowed() {
        ProductDto soap = stocked("Soap", "1000", "500");
        ProductDto rice = stocked("Rice", "1000", "500");
        offer("TEN", rice, PromotionEffect.PERCENT_DISCOUNT, "10", null, null, null, false);
        asCashier();
        SalesInvoiceDto first = saleService.processSale(null, sale(List.of(line(soap, "1")), 1,
                null, null));
        String lineUid = invoiceService.listLines(first.uid()).get(0).uid();

        asRoot();
        PosExchangeDto swapped = exchangeService.exchange(first.uid(), "swap-1",
                new PosExchangeRequest(new PosSaleReturnRequest("wrong item", null,
                        List.of(new PosSaleReturnRequest.LineDto(lineUid, BigDecimal.ONE))),
                        sale(List.of(line(rice, "1")), 1, new BigDecimal("1062"), null)));

        SalesInvoiceDto sold = swapped.sale();
        assertThat(sold.grossTotalAmount()).isEqualByComparingTo("1062");
        assertThat(swapped.cashToHand()).isEqualByComparingTo("118");
        assertThat(sold.offerSavingAmount()).isEqualByComparingTo("118");
    }

    @Test
    void anotherCompanysIds_areRefused() {
        Organisation other = organisations.save(new Organisation("Other Org"));
        Company theirs = companies.save(new Company(other, "OTHER", "Other Co"));
        asCashier();

        assertThatThrownBy(() -> quoteService.offlineOffers(theirs.getId()))
                .isInstanceOf(RuntimeException.class);
        LocalDate today = LocalDate.now();
        assertThatThrownBy(() -> offersReport.report(theirs.getId(), today, today, null, true))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void anOfferOnGoodsSoldByAmount_stillRespectsTheMaximumSaleWeight() {
        var kg = unitService.create(new CreateUnitOfMeasureRequest(company.getUid(), "KG",
                "Kilogram", "kg", com.erp.modules.products.domain.enums.DimensionType.WEIGHT,
                (short) 3, true));
        unitId = kg.id();
        unitUid = kg.uid();
        ProductDto rice = stocked("Rice", "1000", "500");
        jdbc.update("UPDATE products SET is_weighed = true, max_sale_weight = 1.5 WHERE id = ?",
                rice.id());
        offer("HALF", rice, PromotionEffect.PERCENT_DISCOUNT, "50", null, null, null, false);
        List<PosSaleRequest.LineItem> lines = List.of(new PosSaleRequest.LineItem(rice.id(),
                unitId, BigDecimal.ONE, null, null, null, new BigDecimal("1180")));
        asCashier();

        assertThatThrownBy(() -> saleService.processSale(null, sale(lines, 1, null, null)))
                .isInstanceOf(PosSaleFlowException.class)
                .hasMessageContaining("maximum sale weight");
        assertThat(saleService.processSale(null, sale(lines, null, null, null)).grossTotalAmount())
                .isEqualByComparingTo("1180");
    }

    // ---- helpers ----------------------------------------------------------------

    private void settings(BelowCostAction belowCost, DiscountApprovalAction discount,
                          String maxPercent, boolean offersOn) {
        salesSettingsService.update(new UpdateSalesSettingsRequest(company.getUid(), false, null,
                "TZS", true, belowCost, discount,
                maxPercent == null ? null : new BigDecimal(maxPercent),
                null, null, null, null, null, null, null, null, null, null, null, offersOn));
    }

    private ProductDto stocked(String name, String price, String cost) {
        ProductDto dto = productService.create(new CreateProductRequest(company.getUid(), null, name,
                null, ProductType.GOODS, true, true, unitUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null));
        productService.setPrice(dto.uid(),
                new SetProductPriceRequest(priceListUid, new MoneyDto(price, "TZS")));
        txTemplate.execute(s -> {
            outboxPublisher.publish(DomainEventType.STOCK_RECEIVED,
                    DomainEventType.AGG_GOODS_RECEIPT, dto.id(), dto.uid(), company.getId(),
                    branch.getId(), new com.erp.modules.stock.domain.dto.StockReceivedPayload(
                            dto.uid(), company.getId(), branch.getId(), Instant.now(),
                            List.of(new com.erp.modules.stock.domain.dto.StockReceivedPayload
                                    .LineItem(dto.id(), dto.uid(), null, new BigDecimal("500"),
                                    new BigDecimal(cost)))));
            return null;
        });
        dispatcher.dispatchOne(pendingEvent(DomainEventType.STOCK_RECEIVED, dto.uid()));
        return dto;
    }

    private PromotionDto offer(String code, ProductDto product, PromotionEffect effect, String value,
                               String buy, String get, Integer limit, boolean belowCost) {
        return pricingRules.createPromotion(new CreatePromotionRequest(company.getUid(), code, code,
                PromotionTarget.PRODUCT, product.uid(), null, effect, new BigDecimal(value),
                LocalDate.now().minusDays(1), LocalDate.now().plusDays(1), (short) 0,
                null, null, null, limit, null, null, null, null, null, null, null,
                buy == null ? null : new BigDecimal(buy),
                get == null ? null : new BigDecimal(get), null, belowCost));
    }

    private PosSaleRequest.LineItem line(ProductDto product, String quantity) {
        return new PosSaleRequest.LineItem(
                product.id(), unitId, new BigDecimal(quantity), null, null);
    }

    private PosSaleRequest sale(List<PosSaleRequest.LineItem> lines, Integer offersVersion,
                                BigDecimal expectedTotal, BillDiscountRequest bill) {
        return new PosSaleRequest(sessionUid, customerId, null, "TZS", lines, null, null, null,
                null, null, null, null, null, null, null, null, offersVersion, expectedTotal, null, bill,
                null);
    }

    private BigDecimal journalDebits(String invoiceUid) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(l.debit_amount), 0) FROM journal_lines l "
                + "JOIN journal_entries e ON e.id = l.entry_id "
                + "WHERE e.source_ref = ? AND e.source_type = 'SALES'", BigDecimal.class, invoiceUid);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private Long pendingEvent(String eventType, String aggregateUid) {
        return domainEventRepo.findAll().stream()
                .filter(e -> eventType.equals(e.getEventType()))
                .filter(e -> aggregateUid.equals(e.getAggregateUid()))
                .filter(e -> DomainEventStatus.PENDING == e.getStatus())
                .reduce((x, y) -> y)
                .map(DomainEvent::getId)
                .orElseThrow(() -> new AssertionError("No pending event: " + eventType));
    }

    private void asRoot() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "offer_root", true, company.getId(), branch.getId(), null));
    }

    private void asCashier() {
        RequestContext.set(new RequestContext.Principal(
                cashierId, "offer_cashier", false, company.getId(), branch.getId(), null));
    }
}
