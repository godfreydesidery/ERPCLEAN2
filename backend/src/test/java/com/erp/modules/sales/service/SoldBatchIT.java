package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.erp.modules.cashbank.domain.dto.CreateCashBankAccountRequest;
import com.erp.modules.cashbank.domain.enums.CashBankAccountType;
import com.erp.modules.cashbank.service.CashBankAccountService;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GLConfigResolver;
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
import com.erp.modules.parties.domain.dto.CreateSupplierRequest;
import com.erp.modules.parties.domain.enums.AgentKind;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.domain.enums.SupplierKind;
import com.erp.modules.parties.service.AgentService;
import com.erp.modules.parties.service.CustomerService;
import com.erp.modules.parties.service.SupplierService;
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
import com.erp.modules.purchases.domain.dto.DirectGoodsReceiptLineRequest;
import com.erp.modules.purchases.domain.dto.DirectGoodsReceiptRequest;
import com.erp.modules.purchases.service.DirectGoodsReceiptService;
import com.erp.modules.sales.domain.dto.AddInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.AddPaymentRequest;
import com.erp.modules.sales.domain.dto.AddSalesOrderLineRequest;
import com.erp.modules.sales.domain.dto.CreateDeliveryRequest;
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.CreateSalesInvoiceRequest;
import com.erp.modules.sales.domain.dto.CreateSalesOrderRequest;
import com.erp.modules.sales.domain.dto.DeliveryDto;
import com.erp.modules.sales.domain.dto.FinaliseInvoiceRequest;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosSaleReturnRequest;
import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.SalesOrderDto;
import com.erp.modules.sales.domain.dto.UpdateSalesSettingsRequest;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.modules.stock.domain.dto.AdjustStockRequest;
import com.erp.modules.stock.domain.dto.CreateStockTransferRequest;
import com.erp.modules.stock.domain.entity.StockLocation;
import com.erp.modules.stock.domain.enums.AdjustmentReason;
import com.erp.modules.sales.domain.dto.LineBatchRequest;
import com.erp.modules.sales.domain.dto.SetLineBatchesRequest;
import com.erp.modules.sales.domain.dto.BatchChoicesDto;
import com.erp.modules.sales.domain.enums.ExpiredStockAction;
import com.erp.modules.stock.domain.dto.AssignBatchRequest;
import com.erp.modules.stock.repository.StockLocationRepository;
import com.erp.modules.stock.service.StockLocationSeeder;
import com.erp.modules.stock.service.StockService;
import com.erp.modules.stock.service.StockTransferService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.money.MoneyDto;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventDispatcher;
import com.erp.platform.events.DomainEventRepository;
import com.erp.platform.events.DomainEventStatus;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** ADR-0083 against a real Postgres: what a sale, delivery, return, adjustment and transfer do to batches. */
@AutoConfigureMockMvc
class SoldBatchIT extends PostgresIntegrationTest {


    @Autowired private org.springframework.transaction.PlatformTransactionManager txManager;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private UserBranchRepository userBranches;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;
    @Autowired private PermissionResolver permissionResolver;
    @Autowired private ChartOfAccountService chartOfAccountService;
    @Autowired private FiscalCalendarService fiscalCalendarService;
    @Autowired private GlConfigService glConfigService;
    @Autowired private GLConfigResolver glConfigResolver;
    @Autowired private TaxRateSeeder taxRateSeeder;
    @Autowired private CashBankAccountService cashBankAccountService;
    @Autowired private UnitOfMeasureService unitService;
    @Autowired private PriceListService priceListService;
    @Autowired private ProductService productService;
    @Autowired private AgentService agentService;
    @Autowired private CustomerService customerService;
    @Autowired private SupplierService supplierService;
    @Autowired private DirectGoodsReceiptService directReceipts;
    @Autowired private PosTillService tillService;
    @Autowired private PosSessionService sessionService;
    @Autowired private PosSaleService saleService;
    @Autowired private PosSaleReturnService returnService;
    @Autowired private PosOfflineSyncService offlineService;
    @Autowired private SalesSettingsService salesSettingsService;
    @Autowired private SalesInvoiceService invoiceService;
    @Autowired private SalesInvoiceRepository invoiceRepo;
    @Autowired private SalesOrderService orderService;
    @Autowired private DeliveryService deliveryService;
    @Autowired private StockService stockService;
    @Autowired private com.erp.modules.stock.service.BatchStockService batchStock;
    @Autowired private SoldBatchService soldBatches;
    @Autowired private StockTransferService transferService;
    @Autowired private StockLocationSeeder locationSeeder;
    @Autowired private StockLocationRepository locations;
    @Autowired private DomainEventRepository domainEventRepo;
    @Autowired private DomainEventDispatcher dispatcher;
    @Autowired private JdbcTemplate jdbc;

    private Organisation org;
    private Company company;
    private Branch branch;
    private Branch other;
    private AppUser root;
    private Long cashierId;
    private Long customerId;
    private String customerUid;
    private String agentUid;
    private String supplierUid;
    private String pcsUid;
    private Long pcsId;
    private String priceListUid;
    private PosTillDto till;
    private String sessionUid;
    private ProductDto milk;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        permissionResolver.invalidate();
        org = organisations.save(new Organisation("Serial IT Org"));
        company = companies.save(new Company(org, "SERI", "Serial IT Co"));
        Branch b = new Branch(company, "SR1", "Main shop");
        b.setDefault(true);
        branch = branches.save(b);
        other = branches.save(new Branch(company, "SR2", "Second shop"));
        root = new AppUser("ser_root", passwordEncoder.encode("R00t!Pass1"), "Serial Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root = users.save(root);
        userBranches.save(new UserBranch(root.getId(), branch, root.getId()));
        userBranches.save(new UserBranch(root.getId(), other, root.getId()));
        setRootCtx();

        locationSeeder.seedDefaults(company.getId(), branch.getId(), branch.getCode());
        locationSeeder.seedDefaults(company.getId(), other.getId(), other.getCode());
        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        taxRateSeeder.seedDefaults(company.getId());
        Long cashAcct = new org.springframework.transaction.support.TransactionTemplate(txManager).execute(
                tx -> glConfigResolver.resolve(company.getId(), GlConfigKey.CASH).getId());
        cashBankAccountService.create(new CreateCashBankAccountRequest(
                company.getUid(), null, "POS Cash", CashBankAccountType.CASH, null, null, null,
                jdbc.queryForObject("SELECT uid FROM chart_of_accounts WHERE id = ?", String.class,
                        cashAcct), true));
        var pcs = unitService.create(new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces"));
        pcsUid = pcs.uid();
        pcsId = pcs.id();
        priceListUid = priceListService.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();
        supplierUid = supplierService.create(new CreateSupplierRequest(
                company.getId(), PartyType.INDIVIDUAL, "Phone Supplier",
                null, null, null, null, null, null, null, null, null, null, null, null,
                SupplierKind.GOODS, null, null)).uid();

        AppUser cashier = new AppUser("ser_cashier", passwordEncoder.encode("C@sh1Pass"), "Cashier");
        cashier.setOrganisationId(org.getId());
        cashierId = users.save(cashier).getId();
        UserBranch cb = new UserBranch(cashierId, branch, root.getId());
        cb.markDefault();
        userBranches.save(cb);
        agentUid = agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "Cashier Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.INTERNAL, cashierId)).uid();
        var customer = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Walk-In",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CASH_WALK_IN, null, null, null));
        customerId = customer.id();
        customerUid = customer.uid();
        salesSettingsService.update(new UpdateSalesSettingsRequest(
                company.getUid(), false, null, "TZS", false));
        till = tillService.createTill(new CreatePosTillRequest(company.getUid(), branch.getId(), "Till 1", null));
        till = tillService.setOfflineAllowed(till.uid(), true);
        setCashierCtx();
        sessionUid = sessionService.openSession(new OpenSessionRequest(till.uid(), BigDecimal.ZERO)).uid();
        setRootCtx();
        milk = product("Milk", true);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    // ------------------------------------------------------------------- sale

    @Test
    void aSaleFixesItsBatches_earliestFirst_andTheStockFollows() {
        receive("JUNE", 100, "5");
        receive("MARCH", 10, "5");
        SalesInvoiceDto sale = sell("7", null, null);
        assertThat(soldLots(sale)).containsExactly("MARCH=5", "JUNE=2");
        // The next sale does not promise the same units again although the stock has not moved yet.
        SalesInvoiceDto next = sell("3", null, null);
        assertThat(soldLots(next)).containsExactly("JUNE=3");
        drainOutbox();
        assertThat(lots()).containsExactly("JUNE=0", "MARCH=0");
        assertThat(onHand(milk, branch)).isEqualByComparingTo("0");
    }

    @Test
    void twoLinesOfOneProductShareTheBatches_andTheWholeSaleCanBeVoided() {
        receive("MARCH", 10, "5");
        receive("JUNE", 100, "5");
        setCashierCtx();
        SalesInvoiceDto sale = saleService.processSale(null, new PosSaleRequest(sessionUid, customerId,
                null, "TZS", List.of(item("4", null, null), item("3", null, null)),
                new BigDecimal("1000000"), null));
        assertThat(soldLots(sale)).containsExactly("MARCH=4", "MARCH=1", "JUNE=2");
        drainOutbox();
        assertThat(lots()).containsExactly("JUNE=3", "MARCH=0");
        setRootCtx();
        saleService.reverseSale(sale.uid(), new VoidInvoiceRequest("wrong item", null));
        drainOutbox();
        assertThat(lots()).containsExactly("JUNE=5", "MARCH=5");
    }

    @Test
    void aReturnGoesBackToTheBatchItCameFrom() {
        receive("MARCH", 10, "2");
        SalesInvoiceDto sale = sell("2", null, null);
        drainOutbox();
        receive("JUNE", 100, "5");
        setRootCtx();
        returnService.returnItems(sale.uid(), null, new PosSaleReturnRequest("not wanted", null,
                List.of(new PosSaleReturnRequest.LineDto(
                        invoiceService.listLines(sale.uid()).get(0).uid(), BigDecimal.ONE, null, null))));
        drainOutbox();
        assertThat(lots()).containsExactly("JUNE=5", "MARCH=1");
    }

    @Test
    void choosingABatch_isOffUntilTheCompanySwitchesItOn_thenIsHonoured() {
        receive("MARCH", 10, "5");
        receive("JUNE", 100, "5");
        List<LineBatchRequest> june = List.of(new LineBatchRequest("JUNE", new BigDecimal("2")));
        assertRefused(() -> sell("2", june, null), "switched off");
        rules(ExpiredStockAction.APPROVE, true);
        assertRefused(() -> sell("3", june, null), "add up to 2");
        assertRefused(() -> sell("6", List.of(new LineBatchRequest("JUNE", new BigDecimal("6"))), null),
                "has only 5");
        SalesInvoiceDto sale = sell("2", june, null);
        assertThat(soldLots(sale)).containsExactly("JUNE=2");
        drainOutbox();
        assertThat(lots()).containsExactly("JUNE=3", "MARCH=5");
    }

    @Test
    void expiredStock_needsAnotherPersonsApproval_orIsBlocked() {
        receive("OLD", -1, "5");
        assertThatThrownBy(() -> sell("1", null, null)).hasMessageContaining("has expired")
                .isInstanceOfSatisfying(com.erp.modules.sales.domain.exception.PosSaleFlowException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo("EXPIRED_STOCK_APPROVAL_REQUIRED"));
        assertRefused(() -> sell("1", null, users.findById(cashierId).orElseThrow().getUid()),
                "approval was not accepted");
        SalesInvoiceDto sale = sell("1", null, root.getUid());
        setRootCtx();
        assertThat(invoiceService.listLines(sale.uid()).get(0).batches()).singleElement()
                .satisfies(b -> assertThat(b.expired()).isTrue());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = ?", Long.class,
                com.erp.platform.audit.AuditActions.SALES_EXPIRED_OVERRIDE)).isEqualTo(1);
        rules(ExpiredStockAction.BLOCK, false);
        assertRefused(() -> sell("1", null, root.getUid()), "cannot be sold");
        assertThat(sales()).isEqualTo(1);
        drainOutbox();
        assertThat(lots()).containsExactly("OLD=4");
    }

    @Test
    void aBatchIsGoodOnItsExpiryDate_andUnbatchedStockSellsBeforeExpired() {
        receive("OLD", -1, "5");
        receive("TODAY", 0, "1");
        receive(null, 0, "1");
        assertThat(soldLots(sell("2", null, null))).containsExactly("TODAY=1");
        drainOutbox();
        assertRefused(() -> sell("1", null, null), "Batch OLD");
    }

    @Test
    void anOfflineSaleOfExpiredStock_isRecorded_notRefused() {
        receive("OLD", -1, "5");
        setCashierCtx();
        var sale = new OfflineSyncRequest.OfflineSale(UUID.randomUUID().toString(), "OFF-T1-000301",
                Instant.now().minusSeconds(900), sessionUid, null, customerId, "TZS",
                List.of(new OfflineSyncRequest.Line(milk.id(), pcsId, BigDecimal.ONE,
                        new BigDecimal("1000"), false)),
                List.of(new OfflineSyncRequest.Tender(TenderType.CASH, new BigDecimal("1180"), null)),
                new BigDecimal("1180"), null, null);
        offlineService.sync(new OfflineSyncRequest(till.uid(), List.of(), List.of(sale), List.of()));
        drainOutbox();
        assertThat(sales()).isEqualTo(1);
        assertThat(lots()).containsExactly("OLD=4");
    }

    // ------------------------------------------------------------------- office

    @Test
    void aDraftLineKeepsItsChosenBatch_andGoesBackToAutomatic() {
        receive("MARCH", 10, "5");
        receive("JUNE", 100, "5");
        rules(ExpiredStockAction.APPROVE, true);
        String inv = draft();
        String line = invoiceService.addLine(inv, new AddInvoiceLineRequest(milk.uid(), pcsUid,
                new BigDecimal("2"), null, null, null, null, null, null)).uid();
        invoiceService.setLineBatches(inv, line, new SetLineBatchesRequest(
                List.of(new LineBatchRequest("JUNE", new BigDecimal("2"))), null));
        assertThat(invoiceService.listLines(inv).get(0).batches()).singleElement()
                .satisfies(b -> assertThat(b.lotNumber()).isEqualTo("JUNE"));
        assertThat(lots()).containsExactly("JUNE=5", "MARCH=5");
        invoiceService.setLineBatches(inv, line, new SetLineBatchesRequest(null, null));
        payAndFinalise(inv);
        drainOutbox();
        assertThat(lots()).containsExactly("JUNE=5", "MARCH=3");
    }

    @Test
    void aDeliveryFixesItsBatches_andItsInvoiceDoesNotTakeThemAgain() {
        receive("MARCH", 10, "5");
        receive("JUNE", 100, "5");
        setRootCtx();
        SalesOrderDto so = orderService.create(new CreateSalesOrderRequest(company.getUid(),
                customerUid, agentUid, "TZS", LocalDate.now(), null, null, null, null));
        orderService.addLine(so.uid(), new AddSalesOrderLineRequest(milk.uid(), pcsUid,
                new BigDecimal("6"), null, null, null));
        orderService.confirm(so.uid());
        String soLine = orderService.listLines(so.uid()).get(0).uid();
        DeliveryDto d = deliveryService.create(new CreateDeliveryRequest(so.uid(), LocalDate.now(),
                null, List.of(new CreateDeliveryRequest.DeliveryLineRequest(soLine,
                        new BigDecimal("6")))));
        drainOutbox();
        setRootCtx();
        assertThat(deliveryService.getByUid(d.uid()).lines().get(0).batches())
                .extracting(b -> b.lotNumber()).containsExactly("MARCH", "JUNE");
        payAndFinalise(deliveryService.createInvoiceFromDelivery(d.uid()).uid());
        drainOutbox();
        assertThat(lots()).containsExactly("JUNE=4", "MARCH=0");
    }

    @Test
    void oldStockIsGivenABatch_withoutMovingStock() {
        receive(null, 0, "5");
        setRootCtx();
        assertThat(soldBatches.choices(milk.uid(), null).unbatchedQty()).isEqualByComparingTo("5");
        assertRefused(() -> batchStock.assign(assign("6")), "Only 5");
        batchStock.assign(assign("3"));
        assertThat(lots()).containsExactly("LATE=3");
        assertThat(onHand(milk, branch)).isEqualByComparingTo("5");
        BatchChoicesDto c = soldBatches.choices(milk.uid(), null);
        assertThat(c.unbatchedQty()).isEqualByComparingTo("2");
        assertThat(c.batches()).singleElement().satisfies(b -> assertThat(b.nearExpiry()).isTrue());
    }

    @Test
    void anAdjustmentAndATransferUseTheNamedBatch() {
        receive("MARCH", 10, "5");
        receive("JUNE", 100, "5");
        setRootCtx();
        stockService.adjust(new AdjustStockRequest(milk.uid(), new BigDecimal("-1"),
                AdjustmentReason.COUNT_CORRECTION, "torn", null, null, null, null, null, "JUNE", null, null));
        assertRefused(() -> stockService.adjust(new AdjustStockRequest(milk.uid(), new BigDecimal("-5"),
                AdjustmentReason.COUNT_CORRECTION, "torn", null, null, null, null, null, "JUNE", null, null)),
                "only 4");
        assertRefused(() -> transferService.dispatch(transfer("5")), "only 4");
        String t = transfer("2");
        transferService.dispatch(t);
        drainOutbox();
        assertThat(lots()).containsExactly("JUNE=2", "MARCH=5");
        setCtx(root.getId(), "ser_root", true, other);
        transferService.receive(t);
        drainOutbox();
        assertThat(jdbc.queryForList("""
                SELECT lot_number || '=' || trim_scale(qty_on_hand) FROM stock_batches
                 WHERE location_id = ?""", String.class, shelf(other).getId())).containsExactly("JUNE=2");
    }

    /** What every live client depends on until it starts using batches. */
    @Test
    void anUntrackedProduct_sellsAsBefore_withNoBatchRows() {
        ProductDto bread = product("Bread", false);
        receive(bread, null, 0, "5");
        setCashierCtx();
        saleService.processSale(null, request(new PosSaleRequest.LineItem(bread.id(), pcsId,
                new BigDecimal("2"), null, null, null, null, null)));
        drainOutbox();
        assertThat(onHand(bread, branch)).isEqualByComparingTo("3");
        for (String table : List.of("sale_line_batches", "stock_batches", "stock_batch_entries")) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class)).isZero();
        }
    }

    // ------------------------------------------------------------------- helpers

    private String transfer(String qty) {
        setRootCtx();
        return transferService.create(new CreateStockTransferRequest(shelf(branch).getUid(),
                shelf(other).getUid(), LocalDate.now(), "IN_TRANSIT", null,
                List.of(new CreateStockTransferRequest.LineRequest(milk.uid(), new BigDecimal(qty),
                        null, null, "JUNE")))).uid();
    }

    private AssignBatchRequest assign(String qty) {
        return new AssignBatchRequest(milk.uid(), null, "LATE", null, today().plusDays(30),
                new BigDecimal(qty), "label on the box");
    }

    private void rules(ExpiredStockAction expired, boolean choice) {
        setRootCtx();
        salesSettingsService.update(new UpdateSalesSettingsRequest(company.getUid(), false, null, "TZS",
                false, null, null, null, null, null, null, expired, choice, null));
    }

    private ProductDto product(String name, boolean tracked) {
        ProductDto p = productService.create(new CreateProductRequest(
                company.getUid(), null, name, null, ProductType.GOODS, true, true, pcsUid, null,
                VatStatus.STANDARD, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, tracked, false, tracked, null, null, null));
        productService.setPrice(p.uid(), new SetProductPriceRequest(priceListUid, new MoneyDto("1000", "TZS")));
        return productService.getByUid(p.uid());
    }

    private void receive(String lot, int daysLeft, String qty) {
        receive(milk, lot, daysLeft, qty);
    }

    /** A null lot is stock from before batches: tracking is off while it is received. */
    private void receive(ProductDto p, String lot, int daysLeft, String qty) {
        setRootCtx();
        if (lot == null) {
            jdbc.update("UPDATE products SET lot_tracked = false, expiry_tracked = false WHERE id = ?", p.id());
        }
        directReceipts.receiveDirect(new DirectGoodsReceiptRequest(company.getUid(), supplierUid, "TZS",
                null, List.of(new DirectGoodsReceiptLineRequest(p.uid(), pcsUid, new BigDecimal(qty),
                        new BigDecimal("600"), null, lot, null,
                        lot == null ? null : today().plusDays(daysLeft), null))));
        drainOutbox();
        if (lot == null && p.lotTracked()) {
            jdbc.update("UPDATE products SET lot_tracked = true, expiry_tracked = true WHERE id = ?", p.id());
        }
    }

    private PosSaleRequest.LineItem item(String qty, List<LineBatchRequest> batches, String manager) {
        return new PosSaleRequest.LineItem(milk.id(), pcsId, new BigDecimal(qty), null, null, null,
                null, null, batches, manager);
    }

    private SalesInvoiceDto sell(String qty, List<LineBatchRequest> batches, String manager) {
        setCashierCtx();
        return saleService.processSale(null, request(item(qty, batches, manager)));
    }

    private List<String> soldLots(SalesInvoiceDto sale) {
        return jdbc.queryForList("""
                SELECT b.lot_number || '=' || trim_scale(b.qty_in_base) FROM sale_line_batches b
                  JOIN sales_invoice_lines l ON l.id = b.sales_invoice_line_id
                  JOIN sales_invoices i ON i.id = l.invoice_id WHERE i.uid = ? ORDER BY b.id
                """, String.class, sale.uid());
    }

    private List<String> lots() {
        return jdbc.queryForList("""
                SELECT lot_number || '=' || trim_scale(qty_on_hand) FROM stock_batches
                 WHERE location_id = ? ORDER BY lot_number
                """, String.class, shelf(branch).getId());
    }

    private static LocalDate today() {
        return LocalDate.now(com.erp.platform.common.time.BusinessZone.DEFAULT);
    }

    private void assertRefused(Callable<?> action, String message) {
        assertThatThrownBy(action::call)
                .isInstanceOfAny(ConflictException.class, IllegalArgumentException.class,
                        IllegalStateException.class,
                        com.erp.platform.common.api.NotFoundException.class)
                .hasMessageContaining(message);
    }

    private void assertRefused(Runnable action, String message) {
        assertRefused(() -> {
            action.run();
            return null;
        }, message);
    }

    private PosSaleRequest request(PosSaleRequest.LineItem line) {
        return new PosSaleRequest(sessionUid, customerId, null, "TZS", List.of(line),
                new BigDecimal("1000000"), null);
    }

    private String draft() {
        setRootCtx();
        return invoiceService.create(new CreateSalesInvoiceRequest(
                company.getUid(), customerUid, agentUid, "TZS", null, null)).uid();
    }

    private void payAndFinalise(String invoiceUid) {
        invoiceService.addPayment(invoiceUid, new AddPaymentRequest(TenderType.CASH,
                invoiceService.getByUid(invoiceUid).grossTotalAmount(), "TZS", null));
        invoiceService.finalise(invoiceUid, new FinaliseInvoiceRequest());
    }

    private long sales() {
        return invoiceRepo.findAll().stream().filter(i -> i.getFinalisedAt() != null).count();
    }

    private BigDecimal onHand(ProductDto p, Branch at) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(quantity), 0) FROM stock_on_hand
                WHERE product_id = ? AND branch_id = ?""", BigDecimal.class, p.id(), at.getId());
    }

    private StockLocation shelf(Branch at) {
        return locations.findByCompanyIdAndBranchIdAndIsDefaultTrue(company.getId(), at.getId()).orElseThrow();
    }

    /** Dispatches every pending outbox event (GL posting, stock issue, cash book), in order. */
    private void drainOutbox() {
        Set<Long> tried = new HashSet<>();
        for (int pass = 0; pass < 5; pass++) {
            List<Long> pending = domainEventRepo.findAll().stream()
                    .filter(e -> e.getStatus() == DomainEventStatus.PENDING)
                    .filter(e -> !tried.contains(e.getId()))
                    .sorted(Comparator.comparing(DomainEvent::getId))
                    .map(DomainEvent::getId)
                    .toList();
            if (pending.isEmpty()) {
                return;
            }
            for (Long id : pending) {
                tried.add(id);
                dispatcher.dispatchOne(id);
            }
        }
    }

    private void setCtx(Long userId, String name, boolean isRoot, Branch at) {
        RequestContext.set(new RequestContext.Principal(userId, name, isRoot, company.getId(),
                at.getId(), null, org.getId()));
    }

    private void setRootCtx() {
        setCtx(root.getId(), "ser_root", true, branch);
    }

    private void setCashierCtx() {
        setCtx(cashierId, "ser_cashier", false, branch);
    }
}
