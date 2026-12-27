package com.erp.modules.sales.service;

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
import com.erp.modules.products.domain.dto.CreateUnitOfMeasureRequest;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.service.PriceListService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.products.service.UnitOfMeasureService;
import com.erp.modules.sales.domain.dto.AddRestaurantOrderLineRequest;
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.CreatePrepStationRequest;
import com.erp.modules.sales.domain.dto.CreateRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CreateRestaurantTableRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PrepStationDto;
import com.erp.modules.sales.domain.dto.ReplaceCategoryRoutesRequest;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantTableDto;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.modules.stock.domain.dto.StockReceivedPayload;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.platform.common.money.MoneyDto;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventDispatcher;
import com.erp.platform.events.DomainEventRepository;
import com.erp.platform.events.DomainEventStatus;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.jwt.JwtService;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A small restaurant for the ADR-0085 part C tests: one branch with two tables and an open shift, a
 * second branch, and staff who hold the shipped CASHIER, WAITER and BRANCH_MANAGER roles. Nobody but
 * root is root, so permission checks are genuine.
 */
@AutoConfigureMockMvc
abstract class RestaurantServiceITBase extends PostgresIntegrationTest {

    protected AppUser waiter;
    protected AppUser manager;
    protected Branch otherBranch;
    protected RestaurantTableDto table2;

    @Autowired protected MockMvc mockMvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected JwtService jwtService;

    @Autowired protected OrganisationRepository  organisations;
    @Autowired protected CompanyRepository       companies;
    @Autowired protected BranchRepository        branches;
    @Autowired protected AppUserRepository       users;
    @Autowired protected UserBranchRepository    userBranches;
    @Autowired protected PasswordEncoder         passwordEncoder;
    @Autowired protected IamTestData             testData;

    @Autowired protected ChartOfAccountService   chartOfAccountService;
    @Autowired protected ChartOfAccountRepository chartOfAccountRepo;
    @Autowired protected FiscalCalendarService   fiscalCalendarService;
    @Autowired protected GlConfigService         glConfigService;
    @Autowired protected TaxRateSeeder           taxRateSeeder;

    @Autowired protected CashBankAccountService  cashBankAccountService;
    @Autowired protected UnitOfMeasureService    unitService;
    @Autowired protected PriceListService        priceListService;
    @Autowired protected ProductService          productService;
    @Autowired protected AgentService            agentService;
    @Autowired protected CustomerService         customerService;
    @Autowired protected PosTillService          tillService;
    @Autowired protected PosSessionService       sessionService;
    @Autowired protected SalesInvoiceRepository  invoiceRepo;
    @Autowired protected StockOnHandRepository   stockOnHandRepo;
    @Autowired protected DomainEventRepository   domainEventRepo;
    @Autowired protected DomainEventDispatcher   dispatcher;
    @Autowired protected OutboxPublisher         outboxPublisher;
    @Autowired protected TransactionTemplate     txTemplate;

    @Autowired protected RestaurantSetupService  setup;
    @Autowired protected RestaurantOrderService  orders;
    @Autowired protected RestaurantReportQuery   reports;
    @Autowired protected PosSaleService          posSales;
    @Autowired protected JdbcTemplate            jdbc;
    @Autowired protected PosSaleReturnService    posReturns;

    protected Company company;
    protected Branch  branch;
    protected Long    rootId;
    protected Long    orgId;
    protected Long    cashierId;
    protected Long    customerId;
    protected Long    pcsId;
    protected String  pcsUid;
    protected String  priceListUid;
    protected String  sessionUid;

    protected PrepStationDto kitchen;
    protected PrepStationDto bar;
    protected RestaurantTableDto table1;
    protected ProductDto tacos;
    protected ProductDto latte;
    protected ProductDto cake;


    @BeforeEach
    void setUp() {
        testData.clearAll();

        Organisation org = organisations.save(new Organisation("Restaurant IT Org"));
        orgId = org.getId();
        company = companies.save(new Company(org, "RESTO", "Cafe Restaurant Co"));
        branch  = branches.save(new Branch(company, "RS1", "Cafe Branch"));

        AppUser root = new AppUser("resto_root", passwordEncoder.encode("R00t!Pass1"), "Resto Manager");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root   = users.save(root);
        rootId = root.getId();
        setRootCtx();

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        taxRateSeeder.seedDefaults(company.getId());

        String cashGlUid = chartOfAccountRepo
                .findByCompanyIdAndAccountCode(company.getId(), "1000")
                .or(() -> chartOfAccountRepo.findByCompanyIdAndAccountCode(company.getId(), "1100"))
                .map(a -> a.getUid())
                .orElseThrow();
        cashBankAccountService.create(new CreateCashBankAccountRequest(
                company.getUid(), null, "Till Cash", CashBankAccountType.CASH,
                null, null, null, cashGlUid, true));

        pcsUid       = unitService.create(new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces")).uid();
        pcsId        = unitService.getByUid(pcsUid).id();
        priceListUid = priceListService.create(new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();

        AppUser cashier = new AppUser("resto_cashier", passwordEncoder.encode("C@sh1Pass"), "Asha Waiter");
        cashier.setOrganisationId(org.getId());
        cashier   = users.save(cashier);
        cashierId = cashier.getId();
        userBranches.save(new UserBranch(cashierId, branch, rootId));

        agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "Asha Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.INTERNAL, cashierId));
        customerId = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Walk-In Customer",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CASH_WALK_IN, null, null, null)).id();

        // Restaurant setup: Kitchen is the first station (auto-default), Bar takes "Drinks".
        kitchen = setup.createStation(new CreatePrepStationRequest(null, "Kitchen", "192.168.1.50", null, false));
        bar     = setup.createStation(new CreatePrepStationRequest(null, "Bar", "192.168.1.51", 9100, false));
        setup.replaceCategoryRoutes(new ReplaceCategoryRoutesRequest(null,
                List.of(new ReplaceCategoryRoutesRequest.Route("  drinks ", bar.uid()))));
        table1 = setup.createTable(new CreateRestaurantTableRequest(null, "T1", (short) 4, "Inside", 1));

        tacos = menuItem("Grilled Chicken Tacos", "12000", "Food");
        latte = menuItem("Pumpkin Spice Latte", "6000", "Drinks");
        cake  = menuItem("Brownie Cake", "7000", null);

        grantRole(cashierId, "CASHIER");
        testData.seedMembership(users.findById(cashierId).orElseThrow().getUid(), company.getUid());
        waiter  = staff("svc_waiter", "Neema Waiter", "WAITER");
        manager = staff("svc_manager", "Baraka Manager", "BRANCH_MANAGER");
        otherBranch = branches.save(new Branch(company, "RS2", "Other Branch"));
        table2 = setup.createTable(new CreateRestaurantTableRequest(null, "T2", (short) 4, "Inside", 2));

        String tillUid = tillService.createTill(new CreatePosTillRequest(
                company.getUid(), branch.getId(), "Till 1", null)).uid();
        setCashierCtx();
        sessionUid = sessionService.openSession(new OpenSessionRequest(tillUid, BigDecimal.ZERO)).uid();
    }

    protected ProductDto menuItem(String name, String price, String category) {
        ProductDto dto = productService.create(new CreateProductRequest(
                company.getUid(), null, name, null,
                ProductType.GOODS, true, true, pcsUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null,
                category, null, null, null, null, null, null, null, null));
        productService.setPrice(dto.uid(), new SetProductPriceRequest(priceListUid, new MoneyDto(price, "TZS")));
        return productService.getByUid(dto.uid());
    }

    protected AddRestaurantOrderLineRequest item(ProductDto p) {
        return new AddRestaurantOrderLineRequest(p.id(), pcsId, null, null);
    }

    /** Real stock behind the sale: the negative-stock guard refuses an oversell. */
    protected void stock(ProductDto... products) {
        setRootCtx();
        for (ProductDto product : products) {
            StockReceivedPayload payload = new StockReceivedPayload(
                    product.uid(), company.getId(), branch.getId(), Instant.now(),
                    List.of(new StockReceivedPayload.LineItem(
                            product.id(), product.uid(), null, new BigDecimal("50"), new BigDecimal("500"))));
            txTemplate.execute(s -> {
                outboxPublisher.publish(DomainEventType.STOCK_RECEIVED,
                        DomainEventType.AGG_GOODS_RECEIPT, product.id(), product.uid(),
                        company.getId(), branch.getId(), payload);
                return null;
            });
            Long eventId = domainEventRepo.findAll().stream()
                    .filter(e -> DomainEventType.STOCK_RECEIVED.equals(e.getEventType()))
                    .filter(e -> product.uid().equals(e.getAggregateUid()))
                    .filter(e -> DomainEventStatus.PENDING == e.getStatus())
                    .reduce((a, b) -> b)
                    .map(DomainEvent::getId)
                    .orElseThrow();
            dispatcher.dispatchOne(eventId);
        }
    }

    protected void grantRole(Long userId, String roleCode) {
        jdbc.update("""
                INSERT INTO user_role (uid, user_id, role_id, company_id, granted_at, granted_by, version)
                SELECT ?, ?, r.id, ?, now(), ?, 0 FROM roles r
                WHERE r.code = ? AND r.organisation_id IS NULL""",
                "UR-" + roleCode + "-" + userId, userId, company.getId(), rootId, roleCode);
    }

    protected void dispatchPending(String eventType, String aggregateUid) {
        Long eventId = domainEventRepo.findAll().stream()
                .filter(e -> eventType.equals(e.getEventType()))
                .filter(e -> aggregateUid.equals(e.getAggregateUid()))
                .filter(e -> DomainEventStatus.PENDING == e.getStatus())
                .reduce((x, y) -> y)
                .map(DomainEvent::getId)
                .orElseThrow(() -> new AssertionError("No PENDING " + eventType));
        dispatcher.dispatchOne(eventId);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    /** A user of this branch holding one shipped role. */
    protected AppUser staff(String username, String name, String role) {
        AppUser u = new AppUser(username, passwordEncoder.encode("St@ff1Pass"), name);
        u.setOrganisationId(orgId);
        u = users.save(u);
        testData.seedMembership(u.getUid(), company.getUid());
        userBranches.save(new UserBranch(u.getId(), branch, rootId));
        grantRole(u.getId(), role);
        return u;
    }

    protected void setRootCtx() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "resto_root", true, company.getId(), branch.getId(), null, orgId));
    }

    protected void setCashierCtx() {
        RequestContext.set(new RequestContext.Principal(
                cashierId, "resto_cashier", false, company.getId(), branch.getId(), null, orgId));
    }

    protected void as(AppUser user) {
        RequestContext.set(new RequestContext.Principal(user.getId(), user.getUsername(), false,
                company.getId(), branch.getId(), null, orgId));
    }

    protected AppUser cashier() {
        return users.findById(cashierId).orElseThrow();
    }

    /** A response through the real security chain, as this user in their branch. */
    protected record Reply(int status, JsonNode body, String raw) {
        JsonNode data() {
            return body.path("data");
        }
    }

    protected Reply http(AppUser user, HttpMethod method, String url, Object payload)
            throws Exception {
        return http(user, method, url, payload, null);
    }

    protected Reply http(AppUser user, HttpMethod method, String url, Object payload,
                         String idempotencyKey) throws Exception {
        var token = jwtService.issueAccessToken(user, company.getId(), branch.getId()).value();
        var rb = MockMvcRequestBuilders.request(method, url).header("Authorization", "Bearer " + token);
        if (idempotencyKey != null) {
            rb.header("Idempotency-Key", idempotencyKey);
        }
        if (payload != null) {
            rb.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload));
        }
        var res = mockMvc.perform(rb).andReturn().getResponse();
        String raw = res.getContentAsString(StandardCharsets.UTF_8);
        JsonNode body = raw.startsWith("{") ? json.readTree(raw) : json.createObjectNode();
        return new Reply(res.getStatus(), body, raw);
    }

    /** Dispatches every waiting event, so the ledger and the cash book are up to date. */
    protected void dispatchAll() {
        for (int round = 0; round < 5; round++) {
            var waiting = domainEventRepo.findAll().stream()
                    .filter(e -> DomainEventStatus.PENDING == e.getStatus())
                    .map(DomainEvent::getId).sorted().toList();
            if (waiting.isEmpty()) {
                return;
            }
            waiting.forEach(dispatcher::dispatchOne);
        }
    }

    /** {@code account code -> debit minus credit} of the journal of one source. */
    protected Map<String, BigDecimal> journal(String sourceType, String sourceRef) {
        Map<String, BigDecimal> out = new TreeMap<>();
        jdbc.query("SELECT a.account_code, SUM(l.debit_amount - l.credit_amount)"
                        + " FROM journal_lines l JOIN journal_entries e ON e.id = l.entry_id"
                        + " JOIN chart_of_accounts a ON a.id = l.account_id"
                        + " WHERE e.company_id = ? AND e.source_type = ? AND e.source_ref = ?"
                        + " GROUP BY a.account_code",
                rs -> {
                    out.put(rs.getString(1), rs.getBigDecimal(2).stripTrailingZeros());
                }, company.getId(), sourceType, sourceRef);
        return out;
    }

    /** The account code a ledger key points at. */
    protected String account(String configKey) {
        return jdbc.queryForObject("SELECT a.account_code FROM gl_configs c"
                + " JOIN chart_of_accounts a ON a.id = c.account_id"
                + " WHERE c.company_id = ? AND c.config_key = ?", String.class, company.getId(),
                configKey);
    }

    /** What the cash book has for one source, as "IN 5000 Till Cash". */
    protected List<String> cashBook(String sourceUid) {
        return jdbc.queryForList("SELECT t.direction || ' ' || trim_scale(t.amount) || ' ' || a.name"
                + " FROM cash_transactions t JOIN cash_bank_accounts a ON a.id = t.cash_bank_account_id"
                + " WHERE t.company_id = ? AND t.source_ref = ?", String.class, company.getId(),
                sourceUid);
    }

    protected static BigDecimal money(String amount) {
        return new BigDecimal(amount).stripTrailingZeros();
    }

    /** Net movement per ledger account since the start, debit positive, zero accounts left out. */
    protected Map<String, BigDecimal> ledger() {
        Map<String, BigDecimal> out = new TreeMap<>();
        jdbc.query("""
                SELECT a.account_code, SUM(l.debit_amount - l.credit_amount) AS net
                FROM journal_lines l JOIN chart_of_accounts a ON a.id = l.account_id
                GROUP BY a.account_code HAVING SUM(l.debit_amount - l.credit_amount) <> 0""",
                rs -> {
                    out.put(rs.getString(1), rs.getBigDecimal(2).stripTrailingZeros());
                });
        return out;
    }
}
