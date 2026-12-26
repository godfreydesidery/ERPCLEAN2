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
import com.erp.modules.sales.domain.dto.PayRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.PrepStationDto;
import com.erp.modules.sales.domain.dto.ReplaceCategoryRoutesRequest;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantTableDto;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.modules.stock.domain.dto.StockReceivedPayload;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.repository.StockOnHandRepository;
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
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A small restaurant on a real Postgres for the round 6 tests (ADR-0085): one branch, a till with an
 * open shift, prices that exclude VAT at 18%, and staff who hold the shipped roles rather than root.
 */
abstract class RestaurantItSupport extends PostgresIntegrationTest {

    @Autowired OrganisationRepository  organisations;
    @Autowired CompanyRepository       companies;
    @Autowired BranchRepository        branches;
    @Autowired AppUserRepository       users;
    @Autowired UserBranchRepository    userBranches;
    @Autowired PasswordEncoder         passwordEncoder;
    @Autowired IamTestData             testData;

    @Autowired ChartOfAccountService   chartOfAccountService;
    @Autowired ChartOfAccountRepository chartOfAccountRepo;
    @Autowired FiscalCalendarService   fiscalCalendarService;
    @Autowired GlConfigService         glConfigService;
    @Autowired TaxRateSeeder           taxRateSeeder;

    @Autowired CashBankAccountService  cashBankAccountService;
    @Autowired UnitOfMeasureService    unitService;
    @Autowired PriceListService        priceListService;
    @Autowired ProductService          productService;
    @Autowired AgentService            agentService;
    @Autowired CustomerService         customerService;
    @Autowired PosTillService          tillService;
    @Autowired PosSessionService       sessionService;
    @Autowired SessionReportQuery      sessionReports;
    @Autowired SalesInvoiceRepository  invoiceRepo;
    @Autowired StockOnHandRepository   stockOnHandRepo;
    @Autowired DomainEventRepository   domainEventRepo;
    @Autowired DomainEventDispatcher   dispatcher;
    @Autowired OutboxPublisher         outboxPublisher;
    @Autowired TransactionTemplate     txTemplate;

    @Autowired RestaurantSetupService  setup;
    @Autowired RestaurantOrderService  orders;
    @Autowired RestaurantMenuService   menu;
    @Autowired RestaurantKitchenService kitchenDisplay;
    @Autowired RestaurantReportQuery   reports;
    @Autowired SalesReportQuery        salesReport;
    @Autowired RestaurantInsightsQuery insights;
    @Autowired PosSaleService          posSales;
    @Autowired JdbcTemplate            jdbc;
    @Autowired PosSaleReturnService    posReturns;

    Company company;
    Branch  branch;
    Long    rootId;
    Long    orgId;
    Long    cashierId;
    Long    customerId;
    Long    pcsId;
    String  pcsUid;
    String  priceListUid;
    String  sessionUid;

    PrepStationDto kitchen;
    PrepStationDto bar;
    RestaurantTableDto table1;
    ProductDto tacos;
    ProductDto latte;
    ProductDto cake;

    @Autowired PosTenderAccountService tenderAccounts;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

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

        String tillUid = tillService.createTill(new CreatePosTillRequest(
                company.getUid(), branch.getId(), "Till 1", null)).uid();
        setCashierCtx();
        sessionUid = sessionService.openSession(new OpenSessionRequest(tillUid, BigDecimal.ZERO)).uid();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    void grantRole(Long userId, String roleCode) {
        jdbc.update("""
                INSERT INTO user_role (uid, user_id, role_id, company_id, granted_at, granted_by, version)
                SELECT ?, ?, r.id, ?, now(), ?, 0 FROM roles r
                WHERE r.code = ? AND r.organisation_id IS NULL""",
                "UR-" + roleCode + "-" + userId, userId, company.getId(), rootId, roleCode);
    }

    BigDecimal onHand(ProductDto p) {
        return stockOnHandRepo.findByCompanyIdAndBranchIdAndProductId(company.getId(), branch.getId(), p.id())
                .map(StockOnHand::getQuantity).orElse(BigDecimal.ZERO);
    }

    void dispatchPending(String eventType, String aggregateUid) {
        Long eventId = domainEventRepo.findAll().stream()
                .filter(e -> eventType.equals(e.getEventType()))
                .filter(e -> aggregateUid.equals(e.getAggregateUid()))
                .filter(e -> DomainEventStatus.PENDING == e.getStatus())
                .reduce((x, y) -> y)
                .map(DomainEvent::getId)
                .orElseThrow(() -> new AssertionError("No PENDING " + eventType));
        dispatcher.dispatchOne(eventId);
    }

    ProductDto menuItem(String name, String price, String category) {
        ProductDto dto = productService.create(new CreateProductRequest(
                company.getUid(), null, name, null,
                ProductType.GOODS, true, true, pcsUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null,
                category, null, null, null, null, null, null, null, null));
        productService.setPrice(dto.uid(), new SetProductPriceRequest(priceListUid, new MoneyDto(price, "TZS")));
        return productService.getByUid(dto.uid());
    }

    AddRestaurantOrderLineRequest item(ProductDto p) {
        return new AddRestaurantOrderLineRequest(p.id(), pcsId, null, null);
    }

    RestaurantOrderDto openWith(ProductDto p) {
        RestaurantOrderDto order = orders.open(new CreateRestaurantOrderRequest(null, table1.uid(), null, null));
        return orders.addLine(order.uid(), item(p));
    }

    PayRestaurantOrderRequest payment(BigDecimal expected) {
        return new PayRestaurantOrderRequest(sessionUid, customerId, "TZS", null, null, expected, null, null);
    }

    void stock(ProductDto... products) {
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

    void setRootCtx() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "resto_root", true, company.getId(), branch.getId(), null, orgId));
    }

    void setWaiterCtx(String username) {
        AppUser w = users.findByUsername(username).orElseThrow();
        RequestContext.set(new RequestContext.Principal(
                w.getId(), username, false, company.getId(), branch.getId(), null, orgId));
    }

    void setCashierCtx() {
        RequestContext.set(new RequestContext.Principal(
                cashierId, "resto_cashier", false, company.getId(), branch.getId(), null, orgId));
    }

    /** A user of this branch holding one of the shipped roles; returns their id. */
    Long staff(String username, String name, String roleCode) {
        AppUser w = new AppUser(username, passwordEncoder.encode("W@iter1Pass"), name);
        w.setOrganisationId(orgId);
        w = users.save(w);
        userBranches.save(new UserBranch(w.getId(), branch, rootId));
        grantRole(w.getId(), roleCode);
        return w.getId();
    }

    String userUid(Long id) {
        return users.findById(id).orElseThrow().getUid();
    }

    /** A service item: not kept in stock, sold in pieces, standard VAT. */
    ProductDto serviceItem(String name) {
        return productService.create(new CreateProductRequest(
                company.getUid(), null, name, null,
                ProductType.SERVICE, true, false, pcsUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null));
    }

    /** Dispatches every waiting event, so the ledger and the cash book are up to date. */
    void dispatchAll() {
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

    /** {@code account code -> debit minus credit} of the live journal of one source. */
    java.util.Map<String, BigDecimal> journal(String sourceType, String sourceRef) {
        java.util.Map<String, BigDecimal> out = new java.util.TreeMap<>();
        jdbc.query("SELECT a.account_code AS code, SUM(l.debit_amount - l.credit_amount) AS amount"
                        + " FROM journal_lines l JOIN journal_entries e ON e.id = l.entry_id"
                        + " JOIN chart_of_accounts a ON a.id = l.account_id"
                        + " WHERE e.company_id = ? AND e.source_type = ? AND e.source_ref = ?"
                        + " GROUP BY a.account_code",
                rs -> {
                    out.put(rs.getString("code"), rs.getBigDecimal("amount").stripTrailingZeros());
                }, company.getId(), sourceType, sourceRef);
        return out;
    }

    /** The account code a ledger key points at. */
    String account(String configKey) {
        return jdbc.queryForObject("SELECT a.account_code FROM gl_configs c"
                + " JOIN chart_of_accounts a ON a.id = c.account_id"
                + " WHERE c.company_id = ? AND c.config_key = ?", String.class, company.getId(),
                configKey);
    }

    static BigDecimal money(String v) {
        return new BigDecimal(v).stripTrailingZeros();
    }
}
