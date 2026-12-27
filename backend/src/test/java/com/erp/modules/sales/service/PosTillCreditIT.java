package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erp.modules.ar.domain.dto.ArBalanceDto;
import com.erp.modules.ar.repository.ArReceiptRepository;
import com.erp.modules.ar.service.ArBalanceService;
import com.erp.modules.cashbank.domain.dto.CreateCashBankAccountRequest;
import com.erp.modules.cashbank.domain.enums.CashBankAccountType;
import com.erp.modules.cashbank.service.CashBankAccountService;
import com.erp.modules.gl.repository.ChartOfAccountRepository;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.iam.domain.dto.GrantRoleRequest;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.domain.entity.UserBranch;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.iam.repository.RoleRepository;
import com.erp.modules.iam.repository.UserBranchRepository;
import com.erp.platform.security.jwt.JwtService;
import com.erp.modules.iam.service.UserRoleService;
import com.erp.modules.parties.domain.dto.CreateAgentRequest;
import com.erp.modules.parties.domain.dto.CreateCustomerRequest;
import com.erp.modules.parties.domain.enums.AgentKind;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.repository.CustomerRepository;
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
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PosCustomerAccountDto;
import com.erp.modules.sales.domain.dto.PosDebtPaymentDto;
import com.erp.modules.sales.domain.dto.PosDebtPaymentRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.enums.InvoiceStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.modules.stock.domain.dto.StockReceivedPayload;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.money.MoneyDto;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventDispatcher;
import com.erp.platform.events.DomainEventRepository;
import com.erp.platform.events.DomainEventStatus;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * G-44 — credit sale and debt collection at the till (owner ruling 2026-12-23), end to end against
 * a real Postgres.
 *
 * <p>The cashier here is NOT root: a plain user holding the shipped CASHIER role (which carries
 * neither {@code SALES.CREDIT.OVERRIDE} nor any supervisor authority), so every rule is exercised as
 * a real till operator meets it. The manager holds the shipped SALES_MANAGER role and approves by
 * step-up uid. The last two tests drive the HTTP layer with the cashier's own token, so the
 * {@code @PreAuthorize} gates (AR.VIEW, AR.RECEIPT.RECORD, POS.SALE.CREATE) are proven for a
 * non-root seat too.
 *
 * <p>Prices: 1,000 ex-VAT at 18 % → 1,180 gross per unit.
 */
@AutoConfigureMockMvc
class PosTillCreditIT extends PostgresIntegrationTest {

    private static final BigDecimal UNIT_GROSS = new BigDecimal("1180");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;

    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private UserBranchRepository userBranches;
    @Autowired private RoleRepository roles;
    @Autowired private UserRoleService userRoleService;
    @Autowired private PermissionResolver permissionResolver;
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
    @Autowired private AgentService agentService;
    @Autowired private CustomerService customerService;
    @Autowired private CustomerRepository customerRepo;

    @Autowired private PosTillService tillService;
    @Autowired private PosSessionService sessionService;
    @Autowired private PosSaleService saleService;
    @Autowired private PosCustomerAccountService accountService;
    @Autowired private PosOfflineSyncService offlineService;
    @Autowired private SalesInvoiceRepository invoiceRepo;
    @Autowired private ArBalanceService arBalance;
    @Autowired private ArReceiptRepository arReceiptRepo;

    @Autowired private DomainEventRepository domainEventRepo;
    @Autowired private DomainEventDispatcher dispatcher;
    @Autowired private OutboxPublisher outboxPublisher;
    @Autowired private TransactionTemplate txTemplate;

    private Organisation org;
    private Company company;
    private Branch branch;
    private AppUser root;
    private AppUser cashier;
    private AppUser manager;
    private Long walkInId;
    private Long creditCustomerId;
    private String creditCustomerUid;
    private String pcsUid;
    private String priceListUid;
    private PosTillDto till;
    private String sessionUid;
    private ProductDto bread;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        permissionResolver.invalidate();

        org = organisations.save(new Organisation("Till Credit IT Org"));
        company = companies.save(new Company(org, "TCRED", "Till Credit Co"));
        Branch b = new Branch(company, "TC1", "Till Credit Branch");
        b.setDefault(true);
        branch = branches.save(b);

        root = new AppUser("tcred_root", passwordEncoder.encode("R00t!Pass1"), "Credit Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root = users.save(root);
        assignBranch(root);
        setCtx(root);

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        taxRateSeeder.seedDefaults(company.getId());
        String cashGlUid = chartOfAccountRepo.findByCompanyIdAndAccountCode(company.getId(), "1000")
                .or(() -> chartOfAccountRepo.findByCompanyIdAndAccountCode(company.getId(), "1100"))
                .orElseThrow().getUid();
        cashBankAccountService.create(new CreateCashBankAccountRequest(
                company.getUid(), null, "Till Cash", CashBankAccountType.CASH,
                null, null, null, cashGlUid, true));

        pcsUid = unitService.create(new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces")).uid();
        priceListUid = priceListService.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();
        bread = stocked("Bread", "1000", "200");

        cashier = users.save(newUser("tcred_cashier", "Till Cashier"));
        assignBranch(cashier);
        grantRole(cashier, "CASHIER");
        manager = users.save(newUser("tcred_manager", "Shop Manager"));
        assignBranch(manager);
        grantRole(manager, "SALES_MANAGER");
        setCtx(root);
        agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "Till Cashier Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.INTERNAL, cashier.getId()));

        walkInId = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Walk-In",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CASH_WALK_IN, null, null, null)).id();
        var credit = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Duka la Mama",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT,
                new com.erp.modules.parties.domain.dto.MoneyDto("5000", "TZS"), null, null));
        creditCustomerId = credit.id();
        creditCustomerUid = credit.uid();

        till = tillService.createTill(new CreatePosTillRequest(
                company.getUid(), branch.getId(), "Till 1", null));
        till = tillService.setOfflineAllowed(till.uid(), true);
        setCtx(cashier);
        sessionUid = sessionService.openSession(new OpenSessionRequest(till.uid(), BigDecimal.ZERO)).uid();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    // =========================================================================
    // Who may buy on account
    // =========================================================================

    @Test
    void walkIn_cannotBuyOnAccount() {
        assertThatThrownBy(() -> saleService.processTillSale(null, onAccount(walkInId, 1, List.of(), null)))
                .isInstanceOfSatisfying(PosSaleFlowException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(PosSaleServiceImpl.CREDIT_WALK_IN);
                    assertThat(ex.getMessage()).contains("credit account");
                });
        assertThat(invoiceRepo.findAll()).as("a refused sale leaves nothing behind").isEmpty();
    }

    @Test
    void heldCustomer_cannotBuyOnAccount_butMayStillPayInFull() {
        putOnHold(creditCustomerId);

        assertThatThrownBy(() -> saleService.processTillSale(null,
                onAccount(creditCustomerId, 1, List.of(), null)))
                .isInstanceOfSatisfying(PosSaleFlowException.class, ex ->
                        assertThat(ex.getErrorCode()).isEqualTo(PosSaleServiceImpl.CREDIT_ON_HOLD));

        SalesInvoiceDto paid = saleService.processTillSale(null, onAccount(creditCustomerId, 1,
                List.of(cash(UNIT_GROSS)), null));
        assertThat(paid.status()).as("a hold stops credit, not a fully paid sale")
                .isEqualTo(InvoiceStatus.FINALISED);

        setCtx(root);
        PosCustomerAccountDto account = accountService.account(creditCustomerUid);
        assertThat(account.onHold()).isTrue();
        assertThat(account.creditAllowed()).isFalse();
        assertThat(account.message()).contains("on hold");
    }

    @Test
    void offlineSyncedSaleToCreditCustomer_isNotPosted() {
        var sale = new OfflineSyncRequest.OfflineSale(UUID.randomUUID().toString(), "OFF-T1-000001",
                Instant.now().minusSeconds(60), sessionUid, null, creditCustomerId, "TZS",
                List.of(new OfflineSyncRequest.Line(bread.id(), unitId(), BigDecimal.ONE,
                        new BigDecimal("1000"), false)),
                List.of(new OfflineSyncRequest.Tender(TenderType.CASH, new BigDecimal("100"), null)),
                UNIT_GROSS, null, null);

        var result = offlineService.sync(new OfflineSyncRequest(till.uid(), List.of(), List.of(sale),
                List.of())).sales();

        assertThat(result).singleElement().satisfies(r -> {
            assertThat(r.status()).isEqualTo("HELD");
            assertThat(r.message()).contains("online");
        });
        assertThat(invoiceRepo.findAll()).as("no credit sale may come in through offline sync").isEmpty();
    }

    // =========================================================================
    // The credit limit and the manager step-up
    // =========================================================================

    @Test
    void overTheLimit_refusedWithoutApproval_refusedOnSelfApproval_allowedWithManagerApproval() {
        // 5 x 1,180 = 5,900 on account against a 5,000 limit.
        assertThatThrownBy(() -> saleService.processTillSale(null,
                onAccount(creditCustomerId, 5, List.of(), null)))
                .isInstanceOfSatisfying(PosSaleFlowException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo("CREDIT_LIMIT_EXCEEDED");
                    assertThat(ex.getMessage()).contains("credit limit");
                });

        assertThatThrownBy(() -> saleService.processTillSale(null,
                onAccount(creditCustomerId, 5, List.of(), cashier.getUid())))
                .as("the cashier cannot approve their own credit")
                .isInstanceOfSatisfying(PosSaleFlowException.class, ex ->
                        assertThat(ex.getErrorCode()).isEqualTo("CREDIT_APPROVAL_REFUSED"));
        assertThat(invoiceRepo.findAll()).isEmpty();

        SalesInvoiceDto approved = saleService.processTillSale("credit-over-1",
                onAccount(creditCustomerId, 5, List.of(), manager.getUid()));
        assertThat(approved.status()).isEqualTo(InvoiceStatus.FINALISED);
        dispatchSale(approved.uid());

        assertThat(balance()).isEqualByComparingTo("5900");
    }

    @Test
    void withinTheLimit_partPaid_restLandsInAr_andOnlyTheCashCountsInTheDrawer() {
        // 2 x 1,180 = 2,360; 360 in cash now, 2,000 on account.
        SalesInvoiceDto sale = saleService.processTillSale(null, onAccount(creditCustomerId, 2,
                List.of(cash(new BigDecimal("360"))), null));
        assertThat(sale.status()).isEqualTo(InvoiceStatus.FINALISED);
        assertThat(sale.grossTotalAmount()).isEqualByComparingTo("2360");
        dispatchSale(sale.uid());

        assertThat(balance()).as("the unpaid rest is an ordinary AR balance")
                .isEqualByComparingTo("2000");

        setCtx(root);
        assertThat(sessionService.xRead(sessionUid).expectedCashAmount())
                .as("only the cash actually taken is expected in the drawer")
                .isEqualByComparingTo("360");
        PosCustomerAccountDto account = accountService.account(creditCustomerUid);
        assertThat(account.outstanding()).isEqualByComparingTo("2000");
        assertThat(account.creditLimit()).isEqualByComparingTo("5000");
        assertThat(account.available()).isEqualByComparingTo("3000");
        assertThat(account.creditAllowed()).isTrue();
        assertThat(account.overdue()).as("due today, so nothing is overdue yet").isEqualByComparingTo("0");
    }

    @Test
    void notOnAccount_underTenderedSaleIsStillRefused() {
        PosSaleRequest req = new PosSaleRequest(sessionUid, creditCustomerId, null, "TZS",
                List.of(line(1)), List.of(cash(new BigDecimal("100"))), null, null, null, null, null,
                false, null);
        assertThatThrownBy(() -> saleService.processTillSale(null, req))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("do not cover");
    }

    // =========================================================================
    // Debt payment at the till
    // =========================================================================

    @Test
    void debtPayment_appliesOldestFirst_countsInTheDrawer_andIsIdempotent() {
        SalesInvoiceDto first = saleService.processTillSale(null, onAccount(creditCustomerId, 1, List.of(), null));
        dispatchSale(first.uid());
        SalesInvoiceDto second = saleService.processTillSale(null, onAccount(creditCustomerId, 1, List.of(), null));
        dispatchSale(second.uid());
        assertThat(balance()).isEqualByComparingTo("2360");

        setCtx(cashier);
        var req = new PosDebtPaymentRequest(creditCustomerUid, new BigDecimal("1500"), TenderType.CASH, null);
        PosDebtPaymentDto paid = accountService.takeDebtPayment(sessionUid, "debt-key-1", req);

        assertThat(paid.receiptNumber()).isNotBlank();
        assertThat(paid.allocations()).hasSize(2);
        assertThat(paid.allocations().get(0).documentNumber()).isEqualTo(first.invoiceNumber());
        assertThat(paid.allocations().get(0).amount()).isEqualByComparingTo("1180");
        assertThat(paid.allocations().get(1).documentNumber()).isEqualTo(second.invoiceNumber());
        assertThat(paid.allocations().get(1).amount()).isEqualByComparingTo("320");
        assertThat(paid.onAccount()).isEqualByComparingTo("0");
        assertThat(paid.balanceAfter()).isEqualByComparingTo("860");
        assertThat(paid.reference()).as("cash carries no customer-facing reference").isNull();

        PosDebtPaymentDto replay = accountService.takeDebtPayment(sessionUid, "debt-key-1", req);
        assertThat(replay.receiptUid()).as("a retry returns the same receipt").isEqualTo(paid.receiptUid());
        assertThat(arReceiptRepo.findAll()).as("the money is recorded once").hasSize(1);
        assertThat(balance()).isEqualByComparingTo("860");

        // Mobile money: needs its reference, and never touches the drawer.
        assertThatThrownBy(() -> accountService.takeDebtPayment(sessionUid, null,
                new PosDebtPaymentRequest(creditCustomerUid, new BigDecimal("100"),
                        TenderType.MOBILE_MONEY, " ")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("reference");
        accountService.takeDebtPayment(sessionUid, null, new PosDebtPaymentRequest(
                creditCustomerUid, new BigDecimal("100"), TenderType.MOBILE_MONEY, "MP12345"));

        // Card: the approval number is kept when given but, as on a sale, not insisted on.
        assertThat(accountService.takeDebtPayment(sessionUid, null, new PosDebtPaymentRequest(
                creditCustomerUid, new BigDecimal("50"), TenderType.CARD, " ")).reference()).isNull();
        assertThat(accountService.takeDebtPayment(sessionUid, null, new PosDebtPaymentRequest(
                creditCustomerUid, new BigDecimal("50"), TenderType.CARD, "AP77")).reference())
                .isEqualTo("AP77");

        setCtx(root);
        assertThat(sessionService.xRead(sessionUid).expectedCashAmount())
                .as("cash taken for a debt is expected in the drawer; mobile money and card are not")
                .isEqualByComparingTo("1500");
    }

    @Test
    void debtPayment_refusedForWalkIn_andOnSomeoneElsesSession() {
        setCtx(root);
        String walkInUid = customerRepo.findByCompanyIdAndId(company.getId(), walkInId).orElseThrow().getUid();
        setCtx(cashier);
        assertThatThrownBy(() -> accountService.takeDebtPayment(sessionUid, null,
                new PosDebtPaymentRequest(walkInUid, BigDecimal.TEN, TenderType.CASH, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("credit account");

        setCtx(manager);
        assertThatThrownBy(() -> accountService.takeDebtPayment(sessionUid, null,
                new PosDebtPaymentRequest(creditCustomerUid, BigDecimal.TEN, TenderType.CASH, null)))
                .hasMessageContaining("your own till session");
        assertThat(arReceiptRepo.findAll()).isEmpty();
    }

    // =========================================================================
    // Over HTTP, as the non-root cashier
    // =========================================================================

    @Test
    void http_cashierSellsOnAccount_seesTheBalance_andTakesADebtPayment() throws Exception {
        String token = jwtService.issueAccessToken(cashier, company.getId(), branch.getId()).value();

        mockMvc.perform(post("/api/v1/pos/sales")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "http-credit-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "sessionUid", sessionUid,
                                "customerId", creditCustomerId,
                                "currency", "TZS",
                                "lines", List.of(Map.of("productId", bread.id(), "unitId", unitId(),
                                        "quantity", 1)),
                                "tenders", List.of(),
                                "onAccount", true))))
                .andExpect(status().isCreated());
        dispatchSale(invoiceRepo.findAll().get(0).getUid());

        mockMvc.perform(get("/api/v1/pos/customers/uid/" + creditCustomerUid + "/account")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.creditAllowed").value(true))
                .andExpect(jsonPath("$.data.outstanding").value(1180))
                .andExpect(jsonPath("$.data.available").value(3820));

        mockMvc.perform(post("/api/v1/pos/sessions/uid/" + sessionUid + "/debt-payments")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "http-debt-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "customerUid", creditCustomerUid,
                                "amount", 1180,
                                "tenderType", "CASH"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.receiptNumber").isString())
                .andExpect(jsonPath("$.data.balanceAfter").value(0));
    }

    @Test
    void http_overTheLimit_isA422CarryingTheCodeTheTillOffersAStepUpFor() throws Exception {
        String token = jwtService.issueAccessToken(cashier, company.getId(), branch.getId()).value();
        mockMvc.perform(post("/api/v1/pos/sales")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "sessionUid", sessionUid,
                                "customerId", creditCustomerId,
                                "currency", "TZS",
                                "lines", List.of(Map.of("productId", bread.id(), "unitId", unitId(),
                                        "quantity", 5)),
                                "onAccount", true))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.data.errorCode").value("CREDIT_LIMIT_EXCEEDED"));
    }

    // ------------------------------------------------------------------------- helpers

    private PosSaleRequest onAccount(Long customerId, int qty, List<PosSaleRequest.PosTender> tenders,
                                     String approverUid) {
        return new PosSaleRequest(sessionUid, customerId, null, "TZS", List.of(line(qty)), tenders,
                null, null, null, null, null, true, approverUid);
    }

    private PosSaleRequest.LineItem line(int qty) {
        return new PosSaleRequest.LineItem(bread.id(), unitId(), BigDecimal.valueOf(qty), null, null);
    }

    private static PosSaleRequest.PosTender cash(BigDecimal amount) {
        return new PosSaleRequest.PosTender(TenderType.CASH, amount, null, null, null, null, null);
    }

    private BigDecimal balance() {
        setCtx(root);
        ArBalanceDto b = arBalance.currentBalance(company.getId(), creditCustomerId);
        setCtx(cashier);
        return b.balance();
    }

    private void putOnHold(Long customerId) {
        txTemplate.executeWithoutResult(s -> {
            var c = customerRepo.findByCompanyIdAndId(company.getId(), customerId).orElseThrow();
            c.setManualHold(true);
            c.setCreditHoldReason("Cheque bounced");
            customerRepo.save(c);
        });
    }

    /** Runs every SALE.FINALISED handler (stock, GL, AR open item) for one sale. */
    private void dispatchSale(String invoiceUid) {
        Long id = domainEventRepo.findAll().stream()
                .filter(e -> DomainEventType.SALE_FINALISED.equals(e.getEventType()))
                .filter(e -> invoiceUid.equals(e.getAggregateUid()))
                .filter(e -> e.getStatus() == DomainEventStatus.PENDING)
                .map(DomainEvent::getId)
                .findFirst()
                .orElseThrow(() -> new AssertionError("No pending SALE.FINALISED for " + invoiceUid));
        dispatcher.dispatchOne(id);
    }

    private ProductDto stocked(String name, String price, String onHand) {
        ProductDto dto = productService.create(new CreateProductRequest(
                company.getUid(), null, name, null,
                ProductType.GOODS, true, true, pcsUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null));
        productService.setPrice(dto.uid(), new SetProductPriceRequest(priceListUid, new MoneyDto(price, "TZS")));
        StockReceivedPayload payload = new StockReceivedPayload(
                dto.uid(), company.getId(), branch.getId(), Instant.now(),
                List.of(new StockReceivedPayload.LineItem(dto.id(), dto.uid(), null,
                        new BigDecimal(onHand), new BigDecimal("500"))));
        txTemplate.execute(s -> {
            outboxPublisher.publish(DomainEventType.STOCK_RECEIVED, DomainEventType.AGG_GOODS_RECEIPT,
                    dto.id(), dto.uid(), company.getId(), branch.getId(), payload);
            return null;
        });
        Long eventId = domainEventRepo.findAll().stream()
                .filter(e -> DomainEventType.STOCK_RECEIVED.equals(e.getEventType()))
                .filter(e -> dto.uid().equals(e.getAggregateUid()))
                .filter(e -> e.getStatus() == DomainEventStatus.PENDING)
                .map(DomainEvent::getId)
                .findFirst().orElseThrow();
        dispatcher.dispatchOne(eventId);
        return productService.getByUid(dto.uid());
    }

    private Long unitId() {
        return unitService.getByUid(pcsUid).id();
    }

    private AppUser newUser(String username, String name) {
        AppUser u = new AppUser(username, passwordEncoder.encode("Us3r!Pass1"), name);
        u.setOrganisationId(org.getId());
        return u;
    }

    private void assignBranch(AppUser user) {
        UserBranch ub = new UserBranch(user.getId(), branch, root.getId());
        ub.markDefault();
        userBranches.save(ub);
    }

    private void grantRole(AppUser user, String roleCode) {
        testData.seedMembership(user.getUid(), company.getUid());
        setCtx(root);
        userRoleService.grant(new GrantRoleRequest(user.getUid(),
                roles.findByCode(roleCode).orElseThrow().getUid(), company.getUid(), null));
        permissionResolver.invalidate();
    }

    private void setCtx(AppUser user) {
        RequestContext.set(new RequestContext.Principal(user.getId(), user.getUsername(), user.isRoot(),
                company.getId(), branch.getId(), null, org.getId()));
    }
}
