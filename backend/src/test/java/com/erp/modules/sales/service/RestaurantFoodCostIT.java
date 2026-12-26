package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.cashbank.domain.dto.CreateCashBankAccountRequest;
import com.erp.modules.cashbank.domain.enums.CashBankAccountType;
import com.erp.modules.cashbank.service.CashBankAccountService;
import com.erp.modules.gl.domain.dto.GlPostingExceptionDto;
import com.erp.modules.gl.service.GlPostingExceptionService;
import com.erp.modules.gl.domain.entity.GlConfig;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.repository.ChartOfAccountRepository;
import com.erp.modules.gl.repository.GlConfigRepository;
import com.erp.modules.gl.repository.JournalLineRepository;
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
import com.erp.modules.products.domain.dto.AddComponentRequest;
import com.erp.modules.products.domain.dto.CreatePriceListRequest;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.CreateUnitOfMeasureRequest;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.dto.UpdateComponentRequest;
import com.erp.modules.products.domain.dto.UpdateProductRequest;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.service.PriceListService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.products.service.UnitOfMeasureService;
import com.erp.modules.sales.domain.dto.AddRestaurantOrderLineRequest;
import com.erp.modules.sales.domain.dto.CancelRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.CreatePrepStationRequest;
import com.erp.modules.sales.domain.dto.CreateRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.FoodCostReportDto;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosSaleReturnRequest;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
import com.erp.modules.sales.domain.dto.VoidRestaurantOrderLineRequest;
import com.erp.modules.sales.domain.enums.RestaurantOrderLineStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.modules.sales.domain.enums.RestaurantVoidOutcome;
import com.erp.modules.stock.domain.dto.RecipeCardDto;
import com.erp.modules.stock.domain.dto.StockReceivedPayload;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.modules.stock.service.InventoryGlSeeder;
import com.erp.modules.stock.service.RecipeCardQuery;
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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Kitchen cost through real orders and till sales (ADR-0085 B-2, B-3, B-5): what a void does to
 * stock and the ledger, that a return puts back what the sale took whatever the recipe says now, the
 * recipe card, and the food-cost report.
 */
class RestaurantFoodCostIT extends PostgresIntegrationTest {

    @Autowired private OrganisationRepository  organisations;
    @Autowired private CompanyRepository       companies;
    @Autowired private BranchRepository        branches;
    @Autowired private AppUserRepository       users;
    @Autowired private UserBranchRepository    userBranches;
    @Autowired private PasswordEncoder         passwordEncoder;
    @Autowired private IamTestData             testData;

    @Autowired private ChartOfAccountService   chartOfAccountService;
    @Autowired private ChartOfAccountRepository chartOfAccountRepo;
    @Autowired private FiscalCalendarService   fiscalCalendarService;
    @Autowired private GlConfigService         glConfigService;
    @Autowired private TaxRateSeeder           taxRateSeeder;

    @Autowired private CashBankAccountService  cashBankAccountService;
    @Autowired private UnitOfMeasureService    unitService;
    @Autowired private PriceListService        priceListService;
    @Autowired private ProductService          productService;
    @Autowired private AgentService            agentService;
    @Autowired private CustomerService         customerService;
    @Autowired private PosTillService          tillService;
    @Autowired private PosSessionService       sessionService;
    @Autowired private StockOnHandRepository   stockOnHandRepo;
    @Autowired private DomainEventRepository   domainEventRepo;
    @Autowired private DomainEventDispatcher   dispatcher;
    @Autowired private OutboxPublisher         outboxPublisher;
    @Autowired private TransactionTemplate     txTemplate;

    @Autowired private RestaurantSetupService  setup;
    @Autowired private RestaurantOrderService  orders;
    @Autowired private PosSaleService          posSales;
    @Autowired private JdbcTemplate            jdbc;
    @Autowired private PosSaleReturnService    posReturns;

    private Company company;
    private Branch  branch;
    private Long    rootId;
    private Long    orgId;
    private Long    cashierId;
    private Long    customerId;
    private Long    pcsId;
    private String  pcsUid;
    private String  priceListUid;
    private String  sessionUid;

    @Autowired private RecipeCardQuery         recipeCards;
    @Autowired private FoodCostQuery           foodCost;
    @Autowired private JournalLineRepository   journalLines;
    @Autowired private GlConfigRepository      glConfigRepo;
    @Autowired private GlPostingExceptionService postingExceptions;
    @Autowired private InventoryGlSeeder       inventoryGlSeeder;

    private ProductDto meat;
    private ProductDto veg;
    private ProductDto stew;
    private ProductDto soda;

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
        inventoryGlSeeder.seedDefaults(company.getId());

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

        setup.createStation(new CreatePrepStationRequest(null, "Kitchen", "192.168.1.50", null, false));

        meat = menuItem("Meat", "9000", "Raw");
        veg  = menuItem("Vegetables", "3000", "Raw");
        stew = menuItem("Stew", "12000", "Food");
        soda = menuItem("Soda", "1000", "Drinks");
        // One stew: 0.2 of clean meat (80% of what is bought) and 0.1 of vegetables, 175 at cost 500.
        productService.addComponent(stew.uid(), new AddComponentRequest(meat.uid(), bd("0.2"), bd("80")));
        productService.addComponent(stew.uid(), new AddComponentRequest(veg.uid(), bd("0.1")));

        String tillUid = tillService.createTill(new CreatePosTillRequest(
                company.getUid(), branch.getId(), "Till 1", null)).uid();
        setCashierCtx();
        sessionUid = sessionService.openSession(new OpenSessionRequest(tillUid, BigDecimal.ZERO)).uid();
    }


    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void aVoidAfterCookingTakesTheIngredientsOut_andNotMadeOrNotAskedTakesNothing() {
        stock(meat, veg);
        String order = sentOrder("5");
        BigDecimal meatBefore = onHand(meat);

        voidOne(order, null);
        voidOne(order, RestaurantVoidOutcome.NOT_MADE);
        assertThat(wasteEvents()).isZero();
        voidOne(order, RestaurantVoidOutcome.MADE);
        assertThat(onHand(meat)).as("the void itself waits for no stock").isEqualByComparingTo(meatBefore);
        assertThat(jdbc.queryForList("SELECT COALESCE(void_outcome, 'none') FROM restaurant_order_lines "
                + "WHERE status = 'VOIDED' ORDER BY 1", String.class))
                .containsExactly("MADE", "NOT_MADE", "none");

        dispatchPending(DomainEventType.RESTAURANT_FOOD_WASTED, order);

        assertThat(onHand(meat)).isEqualByComparingTo(meatBefore.subtract(bd("0.25")));
        assertThat(onHand(veg)).isEqualByComparingTo("49.9");
        assertThat(onHand(stew)).isEqualByComparingTo("0");
        assertThat(balance(GlConfigKey.FOOD_WASTE)).isEqualByComparingTo("175");
        assertThat(jdbc.queryForList("SELECT l.debit_amount - l.credit_amount FROM journal_lines l "
                + "JOIN journal_entries e ON e.id = l.entry_id "
                + "WHERE e.description LIKE 'Food waste%' ORDER BY 1", BigDecimal.class))
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(bd("-125"), bd("-50"), bd("50"), bd("125"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM stock_movements WHERE reason_code = "
                + "'WASTE' AND movement_type = 'ADJUSTMENT' AND source_document_uid = ?", Long.class,
                order)).isEqualTo(2);

        // The rest is cancelled as made: two stews more, in one journal.
        setRootCtx();
        orders.cancel(order, new CancelRestaurantOrderRequest("Guest left", null,
                RestaurantVoidOutcome.MADE));
        dispatchPending(DomainEventType.RESTAURANT_FOOD_WASTED, order);
        assertThat(onHand(meat)).isEqualByComparingTo(meatBefore.subtract(bd("0.75")));
        assertThat(balance(GlConfigKey.FOOD_WASTE)).isEqualByComparingTo("525");
    }

    @Test
    void cookedFoodIsTakenOutEvenWhenStockIsShort_andASoldInStockItemAsItself() {
        setRootCtx();
        String order = sentOrder("1");   // nothing was ever received
        voidOne(order, RestaurantVoidOutcome.MADE);
        dispatchPending(DomainEventType.RESTAURANT_FOOD_WASTED, order);
        assertThat(onHand(meat)).isEqualByComparingTo("-0.25");
        assertThat(balance(GlConfigKey.FOOD_WASTE)).as("no cost known yet").isEqualByComparingTo("0");

        stock(soda);
        setCashierCtx();
        RestaurantOrderDto drinks = orders.open(new CreateRestaurantOrderRequest(
                RestaurantOrderType.TAKEAWAY, null, null, null));
        orders.addLine(drinks.uid(), new AddRestaurantOrderLineRequest(soda.id(), pcsId, bd("1"), null));
        orders.send(drinks.uid());
        voidOne(drinks.uid(), RestaurantVoidOutcome.MADE);
        dispatchPending(DomainEventType.RESTAURANT_FOOD_WASTED, drinks.uid());
        assertThat(onHand(soda)).isEqualByComparingTo("49");
        assertThat(balance(GlConfigKey.FOOD_WASTE)).isEqualByComparingTo("500");
    }

    /** The void has happened, so a ledger that cannot take it leaves a posting exception, not a loss. */
    @Test
    void wasteTheLedgerCannotTakeIsListedAndPostedLater() {
        stock(meat, veg);
        GlConfig inventory = glConfigRepo.findByCompanyIdAndConfigKey(company.getId(),
                GlConfigKey.INVENTORY).orElseThrow();
        Long account = inventory.getAccountId();
        txTemplate.executeWithoutResult(s -> glConfigRepo.delete(inventory));
        String order = sentOrder("1");
        voidOne(order, RestaurantVoidOutcome.MADE);
        dispatchPending(DomainEventType.RESTAURANT_FOOD_WASTED, order);

        assertThat(onHand(meat)).isEqualByComparingTo("49.75");
        setRootCtx();
        GlPostingExceptionDto open = postingExceptions.list(company.getId(), null, null, null, false,
                PageRequest.of(0, 20)).getContent().stream()
                .filter(e -> "FOOD_WASTE".equals(e.kind())).findFirst().orElseThrow();
        assertThat(open.amount()).isEqualByComparingTo("175");

        txTemplate.executeWithoutResult(s -> glConfigRepo.save(new GlConfig(company.getId(),
                GlConfigKey.INVENTORY, account, rootId)));
        assertThat(postingExceptions.repost(company.getId(), open.uid(), null).outcome())
                .isEqualTo("REPOSTED");
        assertThat(balance(GlConfigKey.FOOD_WASTE)).isEqualByComparingTo("175");
        assertThat(onHand(meat)).isEqualByComparingTo("49.75");
    }

    @Test
    void aReturnAndAVoidPutBackWhatTheSaleTook_afterTheRecipeChanged() {
        stock(meat, veg, stew);
        String returned = sell(stew, "4");
        String voided = sell(stew, "2");
        assertThat(onHand(meat)).isEqualByComparingTo("48.5");
        assertThat(onHand(veg)).isEqualByComparingTo("49.4");
        assertThat(onHand(stew)).isEqualByComparingTo("50");

        // More meat, no waste, and from now on made in batches: the sales above do not change.
        setRootCtx();
        productService.updateComponent(stew.uid(), meat.uid(),
                new UpdateComponentRequest(bd("0.9"), bd("100")));
        productService.removeComponent(stew.uid(), veg.uid());
        madeInBatches(stew);

        returnOne(returned);
        assertThat(onHand(meat)).isEqualByComparingTo("48.75");
        assertThat(onHand(veg)).isEqualByComparingTo("49.5");
        assertThat(onHand(stew)).isEqualByComparingTo("50");
        setRootCtx();
        posSales.reverseSale(voided, new VoidInvoiceRequest("Wrong table"));
        dispatchPending(DomainEventType.SALE_VOIDED, voided);
        assertThat(onHand(meat)).isEqualByComparingTo("49.25");
        assertThat(onHand(veg)).isEqualByComparingTo("49.7");
        assertThat(onHand(stew)).isEqualByComparingTo("50");

        // Sold now, it leaves as itself, and so it comes back.
        String now = sell(stew, "3");
        assertThat(onHand(stew)).isEqualByComparingTo("47");
        assertThat(onHand(meat)).isEqualByComparingTo("49.25");
        returnOne(now);
        assertThat(onHand(stew)).isEqualByComparingTo("48");
        assertThat(onHand(meat)).isEqualByComparingTo("49.25");
    }

    @Test
    void theRecipeCardCostsOneDish_andNamesWhatHasNoCost() {
        setRootCtx();
        RecipeCardDto none = recipeCards.card(stew.uid(), null);
        assertThat(none.cost()).isNull();
        assertThat(none.foodCostPercent()).isNull();
        assertThat(none.missingCost()).containsExactlyInAnyOrder("Meat", "Vegetables");

        stock(meat);
        RecipeCardDto card = recipeCards.card(stew.uid(), branch.getUid());
        assertThat(card.cost()).isEqualByComparingTo("125");
        assertThat(card.missingCost()).containsExactly("Vegetables");
        assertThat(card.netPrice()).isEqualByComparingTo("12000");
        assertThat(card.currency()).isEqualTo("TZS");
        assertThat(card.marginAmount()).isEqualByComparingTo("11875");
        assertThat(card.foodCostPercent()).isEqualByComparingTo("1.04");
        assertThat(card.components()).filteredOn(c -> c.productName().equals("Meat")).singleElement()
                .satisfies(c -> {
                    assertThat(c.quantity()).isEqualByComparingTo("0.2");
                    assertThat(c.yieldPercent()).isEqualByComparingTo("80");
                    assertThat(c.usedQuantity()).isEqualByComparingTo("0.25");
                    assertThat(c.unitCost()).isEqualByComparingTo("500");
                    assertThat(c.cost()).isEqualByComparingTo("125");
                });

        RecipeCardDto bought = recipeCards.card(meat.uid(), null);
        assertThat(bought.components()).isEmpty();
        assertThat(bought.cost()).isEqualByComparingTo("500");
    }

    @Test
    void madeInBatchesNeedsARecipe_andTheLastIngredientCannotBeRemovedWhileItIsOn() {
        setRootCtx();
        assertThatThrownBy(() -> madeInBatches(soda)).isInstanceOf(IllegalArgumentException.class);
        assertThat(madeInBatches(stew).madeInBatches()).isTrue();
        productService.removeComponent(stew.uid(), veg.uid());
        assertThatThrownBy(() -> productService.removeComponent(stew.uid(), meat.uid()))
                .isInstanceOfAny(IllegalArgumentException.class, IllegalStateException.class,
                        ConflictException.class);
    }

    @Test
    void foodCostIsNetOfReturnsAndVat_withoutChargesAndWithUnknownCostsApart() {
        ProductDto charge = menuItem("Service charge", "1500", null);
        ProductDto fee = menuItem("Delivery fee", "2000", null);
        ProductDto special = menuItem("Chef special", "5000", "Food");
        jdbc.update("UPDATE products SET stockable = false WHERE id IN (?, ?, ?)", charge.id(),
                fee.id(), special.id());
        jdbc.update("INSERT INTO restaurant_settings (uid, company_id, branch_id, "
                + "service_charge_product_id, delivery_fee_product_id) VALUES ('RSET1', ?, ?, ?, ?)",
                company.getId(), branch.getId(), charge.id(), fee.id());
        stock(meat, veg, soda);
        String sale = sell(stew, "4");
        sell(soda, "2");
        sell(charge, "1");
        sell(fee, "1");
        sell(special, "1");   // no recipe and not in stock: its cost is not known
        returnOne(sale);
        String order = sentOrder("1");
        voidOne(order, RestaurantVoidOutcome.MADE);
        dispatchPending(DomainEventType.RESTAURANT_FOOD_WASTED, order);

        LocalDate today = LocalDate.now(ZoneId.of("Africa/Dar_es_Salaam"));
        setRootCtx();
        FoodCostReportDto r = foodCost.foodCost(company.getId(), today, today, branch.getUid());

        assertThat(r.sales()).as("3 stews, 2 sodas, 1 special").isEqualByComparingTo("43000");
        assertThat(r.foodCost()).isEqualByComparingTo("1525");
        assertThat(r.unknownCostSales()).isEqualByComparingTo("5000");
        assertThat(r.foodCostPercent()).as("1,525 of 38,000").isEqualByComparingTo("4.01");
        assertThat(r.waste()).isEqualByComparingTo("175");
        assertThat(r.wastePercent()).isEqualByComparingTo("0.41");
        assertThat(r.staffMeals()).isEqualByComparingTo("0");
        assertThat(r.byDish()).extracting(FoodCostReportDto.Dish::productName)
                .containsExactly("Stew", "Chef special", "Soda");
        assertThat(r.byDish().get(0).quantity()).isEqualByComparingTo("3");
        assertThat(r.byDish().get(0).foodCost()).isEqualByComparingTo("525");
        assertThat(r.byDish().get(1).foodCost()).isNull();
        assertThat(r.byCategory()).extracting(FoodCostReportDto.Category::category)
                .containsExactly("Food", "Drinks");
        assertThat(r.byCategory().get(0).foodCostPercent()).as("525 of 36,000")
                .isEqualByComparingTo("1.46");
        assertThat(foodCost.foodCost(company.getId(), today.minusDays(1), today.minusDays(1), null)
                .sales()).isEqualByComparingTo("0");
    }

    // ---- helpers ------------------------------------------------------------------------------

    private String sentOrder(String quantity) {
        setCashierCtx();
        RestaurantOrderDto order = orders.open(new CreateRestaurantOrderRequest(
                RestaurantOrderType.TAKEAWAY, null, null, null));
        orders.addLine(order.uid(),
                new AddRestaurantOrderLineRequest(stew.id(), pcsId, bd(quantity), null));
        orders.send(order.uid());
        return order.uid();
    }

    private void voidOne(String orderUid, RestaurantVoidOutcome outcome) {
        setRootCtx();
        String line = orders.get(orderUid).lines().stream()
                .filter(l -> l.status() == RestaurantOrderLineStatus.SENT).findFirst().orElseThrow().uid();
        orders.voidLine(orderUid, line,
                new VoidRestaurantOrderLineRequest("Changed mind", BigDecimal.ONE, null, outcome));
    }

    private long wasteEvents() {
        return domainEventRepo.findAll().stream()
                .filter(e -> DomainEventType.RESTAURANT_FOOD_WASTED.equals(e.getEventType())).count();
    }

    private String sell(ProductDto product, String quantity) {
        setCashierCtx();
        String invoice = posSales.processTillSale(null, new PosSaleRequest(sessionUid, customerId, null,
                "TZS", List.of(new PosSaleRequest.LineItem(product.id(), pcsId, bd(quantity), null, null)),
                null, null)).uid();
        setRootCtx();
        dispatchPending(DomainEventType.SALE_FINALISED, invoice);
        return invoice;
    }

    private void returnOne(String invoiceUid) {
        setRootCtx();
        String line = posReturns.listForSale(invoiceUid).lines().get(0).invoiceLineUid();
        String ret = posReturns.returnItems(invoiceUid, null, new PosSaleReturnRequest("cold", null,
                List.of(new PosSaleReturnRequest.LineDto(line, BigDecimal.ONE)))).uid();
        dispatchPending(DomainEventType.POS_SALE_RETURNED, ret);
    }

    private ProductDto madeInBatches(ProductDto p) {
        return productService.updateByUid(p.uid(), new UpdateProductRequest(p.name(), null, p.type(), true,
                true, pcsUid, null, p.vatStatus(), null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, true));
    }

    private BigDecimal balance(GlConfigKey key) {
        return glConfigRepo.findByCompanyIdAndConfigKey(company.getId(), key)
                .map(c -> journalLines.accountBalance(company.getId(), c.getAccountId()))
                .orElse(BigDecimal.ZERO);
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    private BigDecimal onHand(ProductDto p) {
        return stockOnHandRepo.findByCompanyIdAndBranchIdAndProductId(company.getId(), branch.getId(), p.id())
                .map(StockOnHand::getQuantity).orElse(BigDecimal.ZERO);
    }

    private void dispatchPending(String eventType, String aggregateUid) {
        Long eventId = domainEventRepo.findAll().stream()
                .filter(e -> eventType.equals(e.getEventType()))
                .filter(e -> aggregateUid.equals(e.getAggregateUid()))
                .filter(e -> DomainEventStatus.PENDING == e.getStatus())
                .reduce((x, y) -> y)
                .map(DomainEvent::getId)
                .orElseThrow(() -> new AssertionError("No PENDING " + eventType));
        dispatcher.dispatchOne(eventId);
    }

    private ProductDto menuItem(String name, String price, String category) {
        ProductDto dto = productService.create(new CreateProductRequest(
                company.getUid(), null, name, null,
                ProductType.GOODS, true, true, pcsUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null,
                category, null, null, null, null, null, null, null, null));
        productService.setPrice(dto.uid(), new SetProductPriceRequest(priceListUid, new MoneyDto(price, "TZS")));
        return productService.getByUid(dto.uid());
    }

    private void stock(ProductDto... products) {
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

    private void setRootCtx() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "resto_root", true, company.getId(), branch.getId(), null, orgId));
    }

    private void setCashierCtx() {
        RequestContext.set(new RequestContext.Principal(
                cashierId, "resto_cashier", false, company.getId(), branch.getId(), null, orgId));
    }
}
