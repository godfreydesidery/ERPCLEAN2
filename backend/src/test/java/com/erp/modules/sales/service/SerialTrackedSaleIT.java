package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erp.modules.cashbank.domain.dto.CreateCashBankAccountRequest;
import com.erp.modules.cashbank.domain.enums.CashBankAccountType;
import com.erp.modules.cashbank.service.CashBankAccountService;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.iam.domain.dto.GrantRoleRequest;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.domain.entity.Permission;
import com.erp.modules.iam.domain.entity.Role;
import com.erp.modules.iam.domain.entity.UserBranch;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.iam.repository.PermissionRepository;
import com.erp.modules.iam.repository.RoleRepository;
import com.erp.modules.iam.repository.UserBranchRepository;
import com.erp.modules.iam.service.UserRoleService;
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
import com.erp.modules.purchases.domain.dto.GoodsReceiptDto;
import com.erp.modules.purchases.domain.dto.VoidGoodsReceiptRequest;
import com.erp.modules.purchases.service.DirectGoodsReceiptService;
import com.erp.modules.purchases.service.GoodsReceiptService;
import com.erp.modules.sales.domain.dto.AddInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.AddPaymentRequest;
import com.erp.modules.sales.domain.dto.AddSalesOrderLineRequest;
import com.erp.modules.sales.domain.dto.CloseSessionRequest;
import com.erp.modules.sales.domain.dto.CreateDeliveryRequest;
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.CreateSalesInvoiceRequest;
import com.erp.modules.sales.domain.dto.CreateSalesOrderRequest;
import com.erp.modules.sales.domain.dto.CreateSalesReturnRequest;
import com.erp.modules.sales.domain.dto.DeliveryDto;
import com.erp.modules.sales.domain.dto.FinaliseInvoiceRequest;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PosOfflineReviewDto;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosSaleReturnRequest;
import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.PostHeldSaleRequest;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceLineDto;
import com.erp.modules.sales.domain.dto.SalesOrderDto;
import com.erp.modules.sales.domain.dto.UpdateSalesSettingsRequest;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
import com.erp.modules.sales.domain.enums.OfflineReviewKind;
import com.erp.modules.sales.domain.enums.OfflineReviewStatus;
import com.erp.modules.sales.domain.enums.PosReturnDisposition;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.modules.stock.domain.dto.AdjustStockRequest;
import com.erp.modules.stock.domain.dto.CreateStockLocationRequest;
import com.erp.modules.stock.domain.dto.CreateStockTransferRequest;
import com.erp.modules.stock.domain.dto.RegisterSerialsRequest;
import com.erp.modules.stock.domain.dto.RetireSerialsRequest;
import com.erp.modules.stock.domain.dto.SerialSearchDto;
import com.erp.modules.stock.domain.dto.StockTransferDto;
import com.erp.modules.stock.domain.dto.TransferSerialsRequest;
import com.erp.modules.stock.domain.entity.StockLocation;
import com.erp.modules.stock.domain.enums.AdjustmentReason;
import com.erp.modules.stock.domain.enums.LocationType;
import com.erp.modules.stock.repository.StockLocationRepository;
import com.erp.modules.stock.service.SerialSearchQuery;
import com.erp.modules.stock.service.StockLocationSeeder;
import com.erp.modules.stock.service.StockLocationService;
import com.erp.modules.stock.service.StockSerialService;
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
import com.erp.platform.security.jwt.JwtService;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

/**
 * ADR-0078 against a real Postgres: a serial-tracked item (a phone) is sold, voided, returned,
 * transferred, delivered, received and bought back by its IMEI, and never without one. The last
 * tests are the property every live client depends on: with nothing tracked, nothing changes.
 */
@AutoConfigureMockMvc
class SerialTrackedSaleIT extends PostgresIntegrationTest {

    private static final String A = "350000000000001";
    private static final String B = "350000000000002";
    private static final String C = "350000000000003";

    @Autowired private org.springframework.transaction.PlatformTransactionManager txManager;
    @Autowired private MockMvc mockMvc;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private UserBranchRepository userBranches;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;
    @Autowired private PermissionResolver permissionResolver;
    @Autowired private PermissionRepository permissions;
    @Autowired private RoleRepository roles;
    @Autowired private UserRoleService userRoleService;
    @Autowired private JwtService jwtService;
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
    @Autowired private StockLocationService locationService;
    @Autowired private GoodsReceiptService receipts;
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
    @Autowired private SalesReturnService salesReturnService;
    @Autowired private StockService stockService;
    @Autowired private StockSerialService stockSerials;
    @Autowired private SerialSearchQuery serialSearch;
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
    private ProductDto phone;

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
        phone = product("Phone X", true, 12);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    // ------------------------------------------------------------------- counter sale

    @Test
    void sellingOneOfThree_takesExactlyThatUnit_withItsWarranty_andItCannotBeSoldAgain() {
        receive(phone, A, B, C);
        SalesInvoiceDto sale = sell(phone, "1", " " + B + " ");
        drainOutbox();

        assertThat(statusOf(A)).isEqualTo("IN_STOCK");
        assertThat(statusOf(B)).isEqualTo("ISSUED");
        assertThat(statusOf(C)).isEqualTo("IN_STOCK");
        assertThat(onHand(phone, branch)).isEqualByComparingTo("2");
        setRootCtx();
        SalesInvoiceLineDto line = invoiceService.listLines(sale.uid()).get(0);
        assertThat(line.serialTracked()).isTrue();
        assertThat(line.serials()).singleElement().satisfies(s -> {
            assertThat(s.serialNumber()).isEqualTo(B);
            assertThat(s.warrantyMonths()).isEqualTo(12);
            assertThat(s.warrantyUntil()).isEqualTo(LocalDate.now(
                    com.erp.platform.common.time.BusinessZone.DEFAULT).plusMonths(12));
        });

        assertRefused(() -> sell(phone, "1", B), "already");
        assertThat(sales()).isEqualTo(1);
    }

    @Test
    void beforeTheStockHandlerRuns_theSoldUnitIsAlreadyRefused() {
        receive(phone, A, B);
        sell(phone, "1", A);       // the outbox has not run: stock_serials still says IN_STOCK
        assertThat(statusOf(A)).isEqualTo("IN_STOCK");
        assertRefused(() -> sell(phone, "1", A), "already on another sale");
    }

    @Test
    void aTrackedItemIsRefused_withoutANumber_withTooFew_repeated_unknown_orByAmount() {
        receive(phone, A, B, C);
        assertRefused(() -> sell(phone, "1"), "Enter the IMEI");
        assertRefused(() -> sell(phone, "2", A), "Phone X");
        assertRefused(() -> sell(phone, "2", A, A), A);
        assertRefused(() -> sell(phone, "1", "999"), "not on file");
        setCashierCtx();
        assertRefused(() -> saleService.processSale(null, request(new PosSaleRequest.LineItem(
                phone.id(), pcsId, BigDecimal.ONE, null, null, null, new BigDecimal("500"),
                List.of(A)))), "amount");
        assertThat(sales()).isZero();
        assertThat(liveSold()).isZero();

        SalesInvoiceDto two = sell(phone, "2", A, C);
        drainOutbox();
        setRootCtx();
        assertThat(invoiceService.listLines(two.uid()).get(0).serials())
                .extracting(s -> s.serialNumber()).containsExactlyInAnyOrder(A, C);
        assertThat(statusOf(B)).isEqualTo("IN_STOCK");
    }

    @Test
    void aUnitAtAnotherBranch_isRefusedHere() {
        receiveAt(other, phone, A);
        receive(phone, B);
        assertRefused(() -> sell(phone, "1", A), "at another place");
    }

    @Test
    void twoSalesOfOneImeiAtTheSameMoment_exactlyOneSucceeds() throws Exception {
        receive(phone, A, B);
        // Two draft invoices, no till session in common, so nothing serialises them but the IMEI.
        String one = draft();
        String two = draft();
        List<String> results = race(
                () -> invoiceService.addLine(one, line(phone, "1", A)),
                () -> invoiceService.addLine(two, line(phone, "1", A)));
        assertThat(results).filteredOn("OK"::equals).hasSize(1);
        assertThat(results).filteredOn(r -> r.contains("sale")).hasSize(1);
        assertThat(liveSold()).isEqualTo(1);

        // And at a till.
        List<String> tills = race(() -> sell(phone, "1", B), () -> sell(phone, "1", B));
        assertThat(tills).filteredOn("OK"::equals).hasSize(1);
        assertThat(sales()).isEqualTo(1);
        assertThat(liveSold()).isEqualTo(2);
    }

    // ------------------------------------------------------------------- void and return

    @Test
    void voidingASale_putsItsUnitsBack_andTheyCanBeSoldAgain() {
        receive(phone, A, B);
        SalesInvoiceDto sale = sell(phone, "1", A);
        drainOutbox();
        setRootCtx();
        saleService.reverseSale(sale.uid(), new VoidInvoiceRequest("wrong phone", null));
        drainOutbox();
        assertThat(statusOf(A)).isEqualTo("IN_STOCK");
        assertThat(onHand(phone, branch)).isEqualByComparingTo("2");
        assertThat(liveSold()).isZero();
        sell(phone, "1", A);
        drainOutbox();
        assertThat(statusOf(A)).isEqualTo("ISSUED");
    }

    @Test
    void voidBeforeTheSaleReachedStock_leavesTheUnitInStock() {
        receive(phone, A);
        SalesInvoiceDto sale = sell(phone, "1", A);
        setRootCtx();
        saleService.reverseSale(sale.uid(), new VoidInvoiceRequest("wrong phone", null));
        drainOutbox();
        assertThat(statusOf(A)).isEqualTo("IN_STOCK");
        assertThat(onHand(phone, branch)).isEqualByComparingTo("1");
        assertThat(openPostingExceptions()).isZero();
    }

    @Test
    void aReturnMustNameAUnitOfThatSale_andOnlyThatUnitComesBack() {
        receive(phone, A, B, C);
        SalesInvoiceDto sale = sell(phone, "2", A, B);
        SalesInvoiceDto second = sell(phone, "1", C);
        drainOutbox();
        setRootCtx();
        String lineUid = invoiceService.listLines(sale.uid()).get(0).uid();
        assertThat(returnService.listForSale(sale.uid()).lines().get(0).serialNumbers())
                .containsExactlyInAnyOrder(A, B);

        assertRefused(() -> giveBack(sale, lineUid), "Enter the IMEI");
        assertRefused(() -> giveBack(sale, lineUid, C), "not on this sale");
        giveBack(sale, lineUid, B);
        drainOutbox();
        assertThat(statusOf(A)).isEqualTo("ISSUED");
        assertThat(statusOf(B)).isEqualTo("IN_STOCK");
        assertThat(statusOf(C)).isEqualTo("ISSUED");
        setRootCtx();
        assertRefused(() -> giveBack(sale, lineUid, B), "already returned");
        assertThat(returnService.listForSale(sale.uid()).lines().get(0).serialNumbers())
                .containsExactly(A);
        assertThat(second.uid()).isNotEqualTo(sale.uid());
        sell(phone, "1", B);
    }

    /** ADR-0080: the damaged unit goes to quarantine with its stock, so it is not for sale again. */
    @Test
    void aDamagedReturn_putsTheUnitInQuarantine_whereItCannotBeSold() {
        receive(phone, A, B);
        SalesInvoiceDto sale = sell(phone, "1", A);
        drainOutbox();
        setRootCtx();
        Long quarantine = locationService.create(new CreateStockLocationRequest("QUAR",
                "Damaged goods", LocationType.QUARANTINE, branch.getUid(), false, null)).id();
        returnService.returnItems(sale.uid(), null, new PosSaleReturnRequest("broken screen", null,
                List.of(new PosSaleReturnRequest.LineDto(
                        invoiceService.listLines(sale.uid()).get(0).uid(), BigDecimal.ONE,
                        PosReturnDisposition.DAMAGED, List.of(A)))));
        drainOutbox();

        assertThat(jdbc.queryForObject("SELECT location_id FROM stock_serials WHERE serial_number = ?",
                Long.class, A)).isEqualTo(quarantine);
        assertThat(statusOf(A)).isEqualTo("IN_STOCK");
        assertThatThrownBy(() -> sell(phone, "1", A)).hasMessageContaining(A);
        sell(phone, "1", B);
    }

    // ------------------------------------------------------------------- outbox

    @Test
    void redeliveredEvents_changeNothingTwice_evenAfterTheUnitWasSoldAgain() {
        receive(phone, A);
        SalesInvoiceDto sale = sell(phone, "1", A);
        drainOutbox();
        setRootCtx();
        giveBack(sale, invoiceService.listLines(sale.uid()).get(0).uid(), A);
        drainOutbox();
        sell(phone, "1", A);
        drainOutbox();
        assertThat(statusOf(A)).isEqualTo("ISSUED");

        jdbc.update("UPDATE domain_events SET status = 'PENDING', dispatched_at = NULL");
        drainOutbox();
        assertThat(statusOf(A)).as("a replayed return must not free a unit sold since")
                .isEqualTo("ISSUED");
        assertThat(onHand(phone, branch)).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stock_serials", Long.class)).isEqualTo(1L);
    }

    @Test
    void anEventWrittenBeforeThisRelease_stillIssuesTheStock() {
        receive(phone, A);
        sell(phone, "1", A);
        jdbc.update("""
                UPDATE domain_events SET payload = jsonb_set(payload, '{lines,0}',
                       (payload #> '{lines,0}') - 'serialNumbers')
                WHERE event_type = 'SALE.FINALISED'""");
        drainOutbox();
        assertThat(onHand(phone, branch)).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM domain_events WHERE status <> 'DISPATCHED'", Long.class)).isZero();
    }

    // ------------------------------------------------------------------- receiving

    @Test
    void receivingWithoutNumbers_orANumberAlreadyInStock_isRefused() {
        assertRefused(() -> receiveQty(phone, "2", List.of(A)), "Phone X");
        assertRefused(() -> receiveQty(phone, "1", null), "Phone X");
        receive(phone, A);
        assertRefused(() -> receiveQty(phone, "1", List.of(A)), "already in stock");
    }

    @Test
    void aPhoneBoughtBack_isInStockAgain_andSellable() {
        receive(phone, A);
        sell(phone, "1", A);
        drainOutbox();
        receive(phone, A);
        assertThat(statusOf(A)).isEqualTo("IN_STOCK");
        // The first sale's claim must not block the second sale of the bought-back phone.
        sell(phone, "1", A);
        drainOutbox();
        assertThat(statusOf(A)).isEqualTo("ISSUED");
        setRootCtx();
        assertThat(serialSearch.search(A)).singleElement()
                .satisfies(s -> assertThat(s.sales()).hasSize(2));
    }

    @Test
    void aReceiptWhosePhoneWasSold_cannotBeVoided_evenWithEnoughStock() {
        GoodsReceiptDto first = receive(phone, A);
        receive(phone, B);
        sell(phone, "1", A);
        drainOutbox();
        setRootCtx();
        assertRefused(() -> receipts.voidReceipt(first.uid(), new VoidGoodsReceiptRequest("error")),
                "already left the branch");
    }

    // ------------------------------------------------------------------- transfer

    @Test
    void aTransferNamesItsUnits_theyCannotBeSoldInTransit_andSellAtTheReceiver() {
        receive(phone, A, B);
        StockTransferDto t = transferService.create(new CreateStockTransferRequest(
                shelf(branch).getUid(), shelf(other).getUid(), LocalDate.now(), "IN_TRANSIT", null,
                List.of(new CreateStockTransferRequest.LineRequest(phone.uid(), BigDecimal.ONE, null, null))));
        String lineUid = t.lines().get(0).uid();
        assertRefused(() -> transferService.dispatch(t.uid()), "Phone X");
        transferService.dispatch(t.uid(), new TransferSerialsRequest(List.of(
                new TransferSerialsRequest.LineSerials(lineUid, List.of(A)))));
        drainOutbox();
        assertRefused(() -> sell(phone, "1", A), "at another place");

        setCtx(root.getId(), "ser_root", true, other);
        transferService.receive(t.uid());
        drainOutbox();
        assertThat(jdbc.queryForObject("SELECT branch_id FROM stock_serials WHERE serial_number = ?",
                Long.class, A)).isEqualTo(other.getId());
        assertRefused(() -> sell(phone, "1", A), "at another place");

        setCtx(root.getId(), "ser_root", true, other);
        String inv = invoiceService.create(new CreateSalesInvoiceRequest(
                company.getUid(), customerUid, agentUid, "TZS", null, null)).uid();
        invoiceService.addLine(inv, line(phone, "1", A));
        payAndFinalise(inv);
        drainOutbox();
        assertThat(statusOf(A)).isEqualTo("ISSUED");
        assertThat(onHand(phone, other)).isEqualByComparingTo("0");
        assertThat(onHand(phone, branch)).isEqualByComparingTo("1");
    }

    // ------------------------------------------------------------------- delivery

    @Test
    void aDeliveryNamesItsUnits_itsInvoiceDoesNotAskAgain_andAReturnBringsTheRightOneBack() {
        receive(phone, A, B, C);
        setRootCtx();
        SalesOrderDto so = orderService.create(new CreateSalesOrderRequest(company.getUid(),
                customerUid, agentUid, "TZS", LocalDate.now(), null, null, null, null));
        orderService.addLine(so.uid(), new AddSalesOrderLineRequest(phone.uid(), pcsUid,
                new BigDecimal("2"), null, null, null));
        orderService.confirm(so.uid());
        var soLine = orderService.listLines(so.uid()).get(0);
        assertThat(soLine.serialTracked()).isTrue();

        assertRefused(() -> deliver(so, soLine.uid(), "2"), "Phone X");
        DeliveryDto d = deliver(so, soLine.uid(), "2", A, B);
        drainOutbox();
        assertThat(statusOf(A)).isEqualTo("ISSUED");
        assertRefused(() -> sell(phone, "1", A), "already");

        setRootCtx();
        String inv = deliveryService.createInvoiceFromDelivery(d.uid()).uid();
        payAndFinalise(inv);
        drainOutbox();
        assertThat(onHand(phone, branch)).isEqualByComparingTo("1");

        setRootCtx();
        String dLine = deliveryService.getByUid(d.uid()).lines().get(0).uid();
        assertRefused(() -> salesReturnService.create(new CreateSalesReturnRequest(d.uid(),
                LocalDate.now(), "faulty", List.of(new CreateSalesReturnRequest.ReturnLineRequest(
                        dLine, BigDecimal.ONE, List.of(C))))), C);
        salesReturnService.create(new CreateSalesReturnRequest(d.uid(), LocalDate.now(), "faulty",
                List.of(new CreateSalesReturnRequest.ReturnLineRequest(dLine, BigDecimal.ONE, List.of(A)))));
        drainOutbox();
        assertThat(statusOf(A)).isEqualTo("IN_STOCK");
        assertThat(statusOf(B)).isEqualTo("ISSUED");
    }

    // ------------------------------------------------------------------- existing stock

    @Test
    void stockFromBeforeTracking_isRegistered_thenSold_andAdjustedByNumber() {
        ProductDto old = product("Old Phone", false, null);
        receiveQty(old, "3", null);
        drainOutbox();
        setRootCtx();
        productService.updateByUid(old.uid(), tracked(old));
        assertRefused(() -> sell(old, "1", A), "not on file");

        setRootCtx();
        assertRefused(() -> stockSerials.register(
                new RegisterSerialsRequest(old.uid(), List.of(A, B, C, "4"))), "Only 3");
        var status = stockSerials.register(new RegisterSerialsRequest(old.uid(), List.of(A, B)));
        assertThat(status.registered()).isEqualTo(2);
        assertThat(status.unregistered()).isEqualByComparingTo("1");
        sell(old, "1", A);
        drainOutbox();

        setRootCtx();
        // Only one of the two left has no number, so taking two out must say which.
        assertRefused(() -> stockService.adjust(adjustment(old, "-2", null)), "Old Phone");
        stockService.adjust(adjustment(old, "-1", List.of(B)));
        assertThat(statusOf(B)).isNotEqualTo("IN_STOCK");
        assertThat(onHand(old, branch)).isEqualByComparingTo("1");
    }

    // ------------------------------------------------------------------- offline

    @Test
    void aTrackedSaleMadeOffline_isHeld_andPostedOnlyWithItsImei() {
        receive(phone, A, B);
        setCashierCtx();
        var sale = new OfflineSyncRequest.OfflineSale(UUID.randomUUID().toString(), "OFF-T1-000201",
                Instant.now().minusSeconds(900), sessionUid, null, customerId, "TZS",
                List.of(new OfflineSyncRequest.Line(phone.id(), pcsId, BigDecimal.ONE,
                        new BigDecimal("1000"), false)),
                List.of(new OfflineSyncRequest.Tender(TenderType.CASH, new BigDecimal("1180"), null)),
                new BigDecimal("1180"), null, null);
        var held = offlineService.sync(new OfflineSyncRequest(till.uid(), List.of(), List.of(sale),
                List.of())).sales().get(0);
        assertThat(held.status()).isEqualTo("HELD");
        assertThat(sales()).isZero();
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("1180"), null));

        setRootCtx();
        PosOfflineReviewDto row = offlineService.listReviews(OfflineReviewStatus.OPEN, 0, 20)
                .getContent().stream().filter(r -> r.kind() == OfflineReviewKind.HELD)
                .findFirst().orElseThrow();
        assertThat(row.postable()).isTrue();
        assertThat(row.serialLines()).singleElement().satisfies(l -> {
            assertThat(l.lineIndex()).isZero();
            assertThat(l.productName()).isEqualTo("Phone X");
        });
        assertRefused(() -> offlineService.postHeldSale(row.uid()), "IMEI");
        assertThat(sales()).isZero();
        offlineService.postHeldSale(row.uid(), new PostHeldSaleRequest(
                List.of(new PostHeldSaleRequest.Line(0, List.of(A)))));
        drainOutbox();
        assertThat(sales()).isEqualTo(1);
        assertThat(statusOf(A)).isEqualTo("ISSUED");
    }

    // ------------------------------------------------------------------- HTTP, roles, tenants

    @Test
    void aNonRootCashier_sellsOverHttp_andAnOldTillIsToldWhatToDo() throws Exception {
        receive(phone, A, B);
        ProductDto bread = product("Bread", false, null);
        receiveQty(bread, "5", null);
        drainOutbox();
        String cashier = tokenWith("ser_seller", "POS.SALE.CREATE", "STOCK.VIEW");
        AppUser seller = users.findByUsername("ser_seller").orElseThrow();
        setRootCtx();
        agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "Seller Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.INTERNAL, seller.getId()));
        PosTillDto till2 = tillService.createTill(
                new CreatePosTillRequest(company.getUid(), branch.getId(), "Till 2", null));
        setCtx(seller.getId(), "ser_seller", false, branch);
        String session2 = sessionService.openSession(
                new OpenSessionRequest(till2.uid(), BigDecimal.ZERO)).uid();
        RequestContext.clear();

        String body = """
                {"sessionUid":"%s","customerId":"%s","currency":"TZS","tenderedAmount":1180,
                 "lines":[{"productId":"%s","unitId":"%s","quantity":1%s}]}""";
        // An old till sends no numbers: a tracked item is refused with what to do ...
        mockMvc.perform(post("/api/v1/pos/sales").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted(session2, customerId, phone.id(), pcsId, "")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0]").value(
                        containsString("update the till")));
        // ... and everything else sells as before.
        mockMvc.perform(post("/api/v1/pos/sales").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted(session2, customerId, bread.id(), pcsId, "")))
                .andExpect(status().is2xxSuccessful());
        mockMvc.perform(post("/api/v1/pos/sales").header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted(session2, customerId, phone.id(), pcsId,
                                ",\"serialNumbers\":[\"" + A + "\"]")))
                .andExpect(status().is2xxSuccessful());
        drainOutbox();
        assertThat(statusOf(A)).isEqualTo("ISSUED");

        // Lookup: the cashier sees the unit but not what it cost or who supplied it.
        mockMvc.perform(get("/api/v1/stock-serials/search").param("serialNumber", A)
                        .header("Authorization", "Bearer " + cashier))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].status").value("SOLD"))
                .andExpect(jsonPath("$.data[0].sales[0].documentNumber").isString())
                .andExpect(jsonPath("$.data[0].supplierName").doesNotExist())
                .andExpect(jsonPath("$.data[0].unitCost").doesNotExist());
        mockMvc.perform(get("/api/v1/stock-serials/search").param("serialNumber", A)
                        .header("Authorization", "Bearer "
                                + tokenWith("ser_buyer", "STOCK.VIEW", "PURCHASE.GOODS_RECEIPT.VIEW")))
                .andExpect(jsonPath("$.data[0].supplierName").value("Phone Supplier"));
        mockMvc.perform(post("/api/v1/stock-serials/register")
                        .header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productUid\":\"" + phone.uid() + "\",\"serialNumbers\":[\"9\"]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void anotherTenant_neitherSeesNorSellsTheUnit() {
        receive(phone, A);
        Organisation org2 = organisations.save(new Organisation("Other Org"));
        Company co2 = companies.save(new Company(org2, "SER2", "Other Co"));
        Branch b2 = new Branch(co2, "OT1", "Other");
        b2.setDefault(true);
        b2 = branches.save(b2);
        AppUser admin2 = new AppUser("ser_admin2", passwordEncoder.encode("U5er!Pass1"), "Admin 2");
        admin2.setOrganisationId(org2.getId());
        admin2 = users.save(admin2);
        RequestContext.set(new RequestContext.Principal(admin2.getId(), "ser_admin2", false,
                co2.getId(), b2.getId(), null));
        assertThat(serialSearch.search(A)).isEmpty();
        assertThatThrownBy(() -> stockSerials.register(
                new RegisterSerialsRequest(phone.uid(), List.of(B))))
                .isInstanceOf(RuntimeException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stock_serials", Long.class)).isEqualTo(1L);
        setRootCtx();
        assertThat(serialSearch.search(A)).extracting(SerialSearchDto::status).containsExactly("IN_STOCK");
    }

    // ------------------------------------------------------------------- untracked: no change

    @Test
    void anUntrackedProduct_sellsVoidsReturnsAndTransfersExactlyAsBefore_withNoSerialRows() {
        ProductDto bread = product("Bread", false, null);
        receiveQty(bread, "20", null);
        drainOutbox();
        SalesInvoiceDto sale = sell(bread, "1.5");
        SalesInvoiceDto wrong = sell(bread, "2");
        drainOutbox();
        assertThat(jdbc.queryForList("""
                SELECT payload::text FROM domain_events WHERE event_type = 'SALE.FINALISED'""",
                String.class)).as("the event is byte for byte what it was before")
                .hasSize(2).noneMatch(p -> p.contains("serial"));
        setRootCtx();
        saleService.reverseSale(wrong.uid(), new VoidInvoiceRequest("mistake", null));
        SalesInvoiceLineDto line = invoiceService.listLines(sale.uid()).get(0);
        assertThat(line.serialTracked()).isFalse();
        assertThat(line.serials()).isNullOrEmpty();
        giveBack(sale, line.uid());
        drainOutbox();
        setRootCtx();
        StockTransferDto t = transferService.create(new CreateStockTransferRequest(
                shelf(branch).getUid(), shelf(other).getUid(), LocalDate.now(), "IN_TRANSIT", null,
                List.of(new CreateStockTransferRequest.LineRequest(bread.uid(), new BigDecimal("4"), null, null))));
        transferService.dispatch(t.uid());
        drainOutbox();
        setRootCtx();
        transferService.receive(t.uid());
        stockService.adjust(new AdjustStockRequest(bread.uid(), new BigDecimal("-1"),
                AdjustmentReason.COUNT_CORRECTION, "broken", null, null, null, null, null));
        drainOutbox();

        assertThat(onHand(bread, branch)).as("20 - 1.5 + 1 returned - 4 sent - 1 adjusted")
                .isEqualByComparingTo("14.5");
        assertThat(onHand(bread, other)).isEqualByComparingTo("4");
        for (String table : List.of("sold_serials", "stock_serials", "stock_transfer_line_serials")) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class))
                    .as(table).isZero();
        }
        assertThat(openPostingExceptions()).isZero();
        // Numbers on an untracked item are a mistake, not something to drop silently.
        assertRefused(() -> sell(bread, "1", A), "not tracked");
    }

    // ------------------------------------------------------------------- numbers from before ADR-0078

    @Test
    void anOldNumberInLowerCase_isFound_sold_searched_andBoughtBack() {
        receive(phone, "SN-ABC1", B);
        keyedInLowerCase("SN-ABC1");
        SalesInvoiceDto sale = sell(phone, "1", "sn-abc1");
        assertRefused(() -> sell(phone, "1", "SN-ABC1"), "already on another sale");
        drainOutbox();
        assertThat(statusOf("sn-abc1")).isEqualTo("ISSUED");
        setRootCtx();
        assertThat(serialSearch.search("SN-abc1")).singleElement().satisfies(u -> {
            assertThat(u.status()).isEqualTo("SOLD");
            assertThat(u.sales()).extracting(SerialSearchDto.Sale::documentUid)
                    .containsExactly(sale.uid());
        });
        receive(phone, "SN-ABC1");
        assertThat(statusOf("sn-abc1")).isEqualTo("IN_STOCK");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stock_serials", Long.class)).isEqualTo(2L);
        sell(phone, "1", "SN-ABC1");
        drainOutbox();
        assertThat(statusOf("sn-abc1")).isEqualTo("ISSUED");
    }

    @Test
    void anOldNumberInLowerCase_cannotBeReceivedTwice() {
        receive(phone, "SN-ABC1");
        keyedInLowerCase("SN-ABC1");
        assertRefused(() -> receiveQty(phone, "1", List.of("SN-ABC1")), "already in stock");
    }

    @Test
    void aNumberLeftBehindAtAnotherBranch_isRegisteredWhereTheUnitIs_onlyWhenItsPlaceHasTooMany() {
        receiveAt(other, phone, A, B);
        receive(phone, C);
        jdbc.update("DELETE FROM stock_serials WHERE serial_number = ?", C);
        setRootCtx();
        RegisterSerialsRequest ask = new RegisterSerialsRequest(phone.uid(), List.of(A));
        assertRefused(() -> stockSerials.register(ask), "already in stock");
        assertThat(branchOf(A)).isEqualTo(other.getId());

        // One of the two left the other shop before units were tracked one by one.
        jdbc.update("UPDATE stock_on_hand SET quantity = 1 WHERE branch_id = ?", other.getId());
        assertThat(stockSerials.register(ask).registered()).isEqualTo(1);
        assertThat(branchOf(A)).isEqualTo(branch.getId());
        assertThat(branchOf(B)).isEqualTo(other.getId());
        sell(phone, "1", A);
    }

    @Test
    void theRefusalNamesTheDraftThatHoldsAUnit_andTheSaleThatHasIt() {
        receive(phone, A, B);
        String draft = draft();
        invoiceService.addLine(draft, line(phone, "1", A));
        assertRefused(() -> sell(phone, "1", A), "draft invoice for Walk-In");
        SalesInvoiceDto sale = sell(phone, "1", B);
        assertRefused(() -> sell(phone, "1", B), sale.invoiceNumber());
    }

    // ------------------------------------------------------------------- numbers whose unit is gone

    @Test
    void aNumberWhoseUnitIsGone_isTakenOffFile_withoutMovingStockOrPosting() {
        receive(phone, A, B);
        // Sold while tracking was off: the stock went down and the number stayed.
        jdbc.update("UPDATE stock_on_hand SET quantity = 1");
        setRootCtx();
        assertThat(stockSerials.stockStatus(phone.uid(), null).surplus()).isEqualByComparingTo("1");
        long moves = count("stock_movements");
        long journals = count("journal_entries");
        long events = count("domain_events");

        assertRefused(() -> stockSerials.retire(retire("  ", A)), "reason");
        var status = stockSerials.retire(retire("Sold before numbers were asked for", A));

        assertThat(status.surplus()).isEqualByComparingTo("0");
        assertThat(status.registered()).isEqualTo(1);
        assertThat(statusOf(A)).isEqualTo("ISSUED");
        assertThat(onHand(phone, branch)).isEqualByComparingTo("1");
        assertThat(count("stock_movements")).isEqualTo(moves);
        assertThat(count("journal_entries")).isEqualTo(journals);
        assertThat(count("domain_events")).isEqualTo(events);
        assertThat(jdbc.queryForList("SELECT detail::text FROM audit_logs WHERE action = 'STOCK.ADJUST'",
                String.class)).anyMatch(d -> d.contains("RETIRE_SERIALS") && d.contains(A)
                        && d.contains("Sold before numbers were asked for"));
        assertThat(serialSearch.search(A)).extracting(SerialSearchDto::status).containsExactly("OUT");
        assertRefused(() -> stockSerials.retire(retire("again", A)), "not in stock");
        assertRefused(() -> sell(phone, "1", A), "not in stock");

        receive(phone, A);   // the customer sells it back
        sell(phone, "1", A);
        drainOutbox();
        assertThat(statusOf(A)).isEqualTo("ISSUED");
    }

    @Test
    void aNumberOnASaleOrADraft_orAtAnotherBranch_orOnItsWay_isNotTakenOffFile() {
        receive(phone, A, B, C);
        receiveAt(other, phone, "D4");
        sell(phone, "1", A);                       // the outbox has not run
        String draft = draft();
        invoiceService.addLine(draft, line(phone, "1", B));
        assertRefused(() -> stockSerials.retire(retire("gone", A)), "on a sale or draft");
        assertRefused(() -> stockSerials.retire(retire("gone", C, B)), "on a sale or draft");
        assertThat(statusOf(C)).as("all or nothing").isEqualTo("IN_STOCK");
        assertRefused(() -> stockSerials.retire(retire("gone", "D4")), "another branch");
        assertRefused(() -> stockSerials.retire(retire("gone", "999")), "not on file");
        drainOutbox();
        setRootCtx();
        assertRefused(() -> stockSerials.retire(retire("gone", A)), "not in stock");

        StockTransferDto t = transferService.create(new CreateStockTransferRequest(
                shelf(branch).getUid(), shelf(other).getUid(), LocalDate.now(), "IN_TRANSIT", null,
                List.of(new CreateStockTransferRequest.LineRequest(phone.uid(), BigDecimal.ONE, null,
                        null))));
        transferService.dispatch(t.uid(), new TransferSerialsRequest(List.of(
                new TransferSerialsRequest.LineSerials(t.lines().get(0).uid(), List.of(C)))));
        drainOutbox();
        setCtx(root.getId(), "ser_root", true, other);
        assertRefused(() -> stockSerials.retire(retire("gone", C)), "Receive the transfer first");
        // Nor can another shop claim a unit a transfer names, whatever the counts say.
        setRootCtx();
        jdbc.update("UPDATE stock_on_hand SET quantity = 0 WHERE branch_id = ?", other.getId());
        jdbc.update("UPDATE stock_on_hand SET quantity = 9 WHERE branch_id = ?", branch.getId());
        assertRefused(() -> stockSerials.register(
                new RegisterSerialsRequest(phone.uid(), List.of(C))), "already in stock");
    }

    @Test
    void theSearchShowsTheDraftThatHoldsAUnit() {
        receive(phone, A);
        String draft = draft();
        invoiceService.addLine(draft, line(phone, "1", A));
        assertThat(serialSearch.search(A)).singleElement().satisfies(u -> {
            assertThat(u.status()).isEqualTo("IN_STOCK");
            assertThat(u.sales()).isEmpty();
            assertThat(u.draft().invoiceUid()).isEqualTo(draft);
            assertThat(u.draft().customerName()).isEqualTo("Walk-In");
            assertThat(u.draft().startedOn()).isNotNull();
        });
        payAndFinalise(draft);
        assertThat(serialSearch.search(A)).singleElement().satisfies(u -> {
            assertThat(u.status()).isEqualTo("SOLD");
            assertThat(u.draft()).isNull();
        });
    }

    @Test
    void stockInAnotherLocationOfTheBranch_isRegisteredThere_andOnlyThisBranchs() {
        receive(phone, A, B);
        StockLocation back = locations.save(new StockLocation(company.getId(), branch.getId(), "BACK",
                "Back store", com.erp.modules.stock.domain.enums.LocationType.WAREHOUSE, false, null));
        jdbc.update("DELETE FROM stock_serials");
        jdbc.update("UPDATE stock_on_hand SET location_id = ? WHERE branch_id = ?", back.getId(),
                branch.getId());
        setRootCtx();
        assertThat(stockSerials.stockStatus(phone.uid(), null).unregistered()).isEqualByComparingTo("0");
        assertThat(stockSerials.stockStatus(phone.uid(), back.getUid()).unregistered())
                .isEqualByComparingTo("2");
        assertThat(stockSerials.register(new RegisterSerialsRequest(phone.uid(), List.of(A),
                back.getUid())).registered()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT location_id FROM stock_serials", Long.class))
                .isEqualTo(back.getId());

        assertThatThrownBy(() -> stockSerials.stockStatus(phone.uid(), shelf(other).getUid()))
                .hasMessageContaining("does not belong to this branch");
        String onItsWay = jdbc.queryForObject("""
                SELECT uid FROM stock_locations WHERE branch_id = ? AND code LIKE 'TRANSIT-%'""",
                String.class, branch.getId());
        assertRefused(() -> stockSerials.register(new RegisterSerialsRequest(phone.uid(), List.of(B),
                onItsWay)), "Receive the transfer first");
    }

    @Test
    void takingANumberOffFile_needsStockAdjust() throws Exception {
        receive(phone, A);
        String body = "{\"productUid\":\"" + phone.uid() + "\",\"serialNumbers\":[\"" + A
                + "\"],\"reason\":\"gone\"}";
        mockMvc.perform(post("/api/v1/stock-serials/retire")
                        .header("Authorization", "Bearer " + tokenWith("ser_viewer", "STOCK.VIEW"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        String keeper = tokenWith("ser_keeper", "STOCK.ADJUST");
        mockMvc.perform(post("/api/v1/stock-serials/retire").header("Authorization", "Bearer " + keeper)
                        .contentType(MediaType.APPLICATION_JSON).content(body.replace("gone", "")))
                .andExpect(status().isBadRequest());
        assertThat(statusOf(A)).isEqualTo("IN_STOCK");
        mockMvc.perform(post("/api/v1/stock-serials/retire").header("Authorization", "Bearer " + keeper)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.registered").value(0));
        assertThat(statusOf(A)).isEqualTo("ISSUED");
    }

    // ------------------------------------------------------------------- packs returned by the piece

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {3, 6, 7, 12})
    void aPackIsReturnedUnitByUnit_andTheRefundsAddUpToThePrice(int size) {
        var box = unitService.create(new CreateUnitOfMeasureRequest(company.getUid(), "BOX", "Box"));
        productService.addBulkPack(phone.uid(), new com.erp.modules.products.domain.dto
                .CreateBulkPackRequest(box.uid(), BigDecimal.valueOf(size)));
        productService.setPrice(phone.uid(), new SetProductPriceRequest(priceListUid,
                new MoneyDto("10000", "TZS"), box.uid()));
        List<String> numbers = java.util.stream.IntStream.range(0, size).mapToObj(i -> "BX" + i).toList();
        receive(phone, numbers.toArray(String[]::new));
        setCashierCtx();
        SalesInvoiceDto sale = saleService.processSale(null, request(new PosSaleRequest.LineItem(
                phone.id(), box.id(), BigDecimal.ONE, null, null, null, null, numbers)));
        drainOutbox();
        setRootCtx();
        String lineUid = invoiceService.listLines(sale.uid()).get(0).uid();
        // What a till works out in floating point, and what it is left with after rounding.
        BigDecimal asSent = new BigDecimal(Double.toString(1.0 / size));
        BigDecimal refunded = BigDecimal.ZERO;
        for (String n : numbers) {
            refunded = refunded.add(returnService.returnItems(sale.uid(), null,
                    new PosSaleReturnRequest("faulty item", null, List.of(
                            new PosSaleReturnRequest.LineDto(lineUid, asSent, null, List.of(n)))))
                    .grossAmount());
        }
        drainOutbox();
        assertThat(refunded).isEqualByComparingTo(sale.grossTotalAmount());
        assertThat(onHand(phone, branch)).isEqualByComparingTo(String.valueOf(size));
        assertThat(jdbc.queryForObject("SELECT SUM(qty_returned) FROM pos_sale_return_lines",
                BigDecimal.class)).isEqualByComparingTo("1");
        assertThat(statusOf(numbers.get(size - 1))).isEqualTo("IN_STOCK");
    }

    @Test
    void aReturnWhoseQuantityAndNumbersDisagree_isRefused() {
        receive(phone, A, B, C);
        SalesInvoiceDto sale = sell(phone, "3", A, B, C);
        drainOutbox();
        setRootCtx();
        String lineUid = invoiceService.listLines(sale.uid()).get(0).uid();
        assertRefused(() -> returnService.returnItems(sale.uid(), null, new PosSaleReturnRequest(
                "faulty item", null, List.of(new PosSaleReturnRequest.LineDto(lineUid,
                new BigDecimal("2"), null, List.of(A))))), "2 needed, 1 entered");
    }

    // ------------------------------------------------------------------- helpers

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

    private ProductDto product(String name, boolean serialTracked, Integer warrantyMonths) {
        ProductDto p = productService.create(new CreateProductRequest(
                company.getUid(), null, name, null, ProductType.GOODS, true, true, pcsUid, null,
                VatStatus.STANDARD, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, serialTracked, null, null, warrantyMonths, null));
        productService.setPrice(p.uid(), new SetProductPriceRequest(priceListUid, new MoneyDto("1000", "TZS")));
        return productService.getByUid(p.uid());
    }

    private com.erp.modules.products.domain.dto.UpdateProductRequest tracked(ProductDto p) {
        return new com.erp.modules.products.domain.dto.UpdateProductRequest(p.name(), null,
                ProductType.GOODS, true, true, pcsUid, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, true, null, null, 6, null);
    }

    private GoodsReceiptDto receive(ProductDto p, String... numbers) {
        GoodsReceiptDto gr = receiveQty(p, String.valueOf(numbers.length), List.of(numbers));
        drainOutbox();
        return gr;
    }

    private void receiveAt(Branch at, ProductDto p, String... numbers) {
        setCtx(root.getId(), "ser_root", true, at);
        directReceipts.receiveDirect(receipt(p, String.valueOf(numbers.length), List.of(numbers)));
        drainOutbox();
        setRootCtx();
    }

    private GoodsReceiptDto receiveQty(ProductDto p, String qty, List<String> numbers) {
        setRootCtx();
        return directReceipts.receiveDirect(receipt(p, qty, numbers));
    }

    private DirectGoodsReceiptRequest receipt(ProductDto p, String qty, List<String> numbers) {
        return new DirectGoodsReceiptRequest(company.getUid(), supplierUid, "TZS", null,
                List.of(new DirectGoodsReceiptLineRequest(p.uid(), pcsUid, new BigDecimal(qty),
                        new BigDecimal("600"), null, null, null, null, numbers)));
    }

    private SalesInvoiceDto sell(ProductDto p, String qty, String... numbers) {
        setCashierCtx();
        return saleService.processSale(null, request(new PosSaleRequest.LineItem(p.id(), pcsId,
                new BigDecimal(qty), null, null, null, null,
                numbers.length == 0 ? null : List.of(numbers))));
    }

    private PosSaleRequest request(PosSaleRequest.LineItem line) {
        return new PosSaleRequest(sessionUid, customerId, null, "TZS", List.of(line),
                new BigDecimal("1000000"), null);
    }

    private void giveBack(SalesInvoiceDto sale, String lineUid, String... numbers) {
        returnService.returnItems(sale.uid(), null, new PosSaleReturnRequest("faulty item", null,
                List.of(new PosSaleReturnRequest.LineDto(lineUid, BigDecimal.ONE, null,
                        numbers.length == 0 ? null : List.of(numbers)))));
    }

    private String draft() {
        setRootCtx();
        return invoiceService.create(new CreateSalesInvoiceRequest(
                company.getUid(), customerUid, agentUid, "TZS", null, null)).uid();
    }

    private AddInvoiceLineRequest line(ProductDto p, String qty, String... numbers) {
        return new AddInvoiceLineRequest(p.uid(), pcsUid, new BigDecimal(qty), null, null, null,
                null, null, List.of(numbers));
    }

    private void payAndFinalise(String invoiceUid) {
        invoiceService.addPayment(invoiceUid, new AddPaymentRequest(TenderType.CASH,
                invoiceService.getByUid(invoiceUid).grossTotalAmount(), "TZS", null));
        invoiceService.finalise(invoiceUid, new FinaliseInvoiceRequest());
    }

    private DeliveryDto deliver(SalesOrderDto so, String lineUid, String qty, String... numbers) {
        setRootCtx();
        return deliveryService.create(new CreateDeliveryRequest(so.uid(), LocalDate.now(), null,
                List.of(new CreateDeliveryRequest.DeliveryLineRequest(lineUid, new BigDecimal(qty),
                        numbers.length == 0 ? null : List.of(numbers)))));
    }

    private AdjustStockRequest adjustment(ProductDto p, String qty, List<String> numbers) {
        return new AdjustStockRequest(p.uid(), new BigDecimal(qty), AdjustmentReason.DAMAGE, "broken",
                null, null, null, null, numbers);
    }

    /** Runs both at once, each on its own thread with root's context; "OK" or the refusal. */
    private List<String> race(Callable<?> first, Callable<?> second) throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (Callable<?> c : List.of(first, second)) {
                futures.add(pool.submit(() -> {
                    setRootCtx();
                    go.await();
                    try {
                        c.call();
                        return "OK";
                    } catch (ConflictException e) {
                        return e.getMessage();
                    } finally {
                        RequestContext.clear();
                    }
                }));
            }
            go.countDown();
            List<String> out = new ArrayList<>();
            for (Future<String> f : futures) {
                out.add(f.get());
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    /** As it was typed before numbers had one spelling. */
    private void keyedInLowerCase(String number) {
        jdbc.update("UPDATE stock_serials SET serial_number = LOWER(serial_number) WHERE serial_number = ?",
                number);
    }

    private RetireSerialsRequest retire(String reason, String... numbers) {
        return new RetireSerialsRequest(phone.uid(), List.of(numbers), reason, null);
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }

    private Long branchOf(String number) {
        return jdbc.queryForObject("SELECT branch_id FROM stock_serials WHERE serial_number = ?",
                Long.class, number);
    }

    private String statusOf(String number) {
        return jdbc.queryForObject("SELECT serial_status FROM stock_serials WHERE serial_number = ?",
                String.class, number);
    }

    private long liveSold() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM sold_serials WHERE released_at IS NULL", Long.class);
    }

    private long sales() {
        return invoiceRepo.findAll().stream().filter(i -> i.getFinalisedAt() != null).count();
    }

    private long openPostingExceptions() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE action = 'GL.POSTING.FAILED'", Long.class);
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

    /** A non-root user of the main branch holding exactly these permissions. */
    private String tokenWith(String username, String... codes) {
        AppUser u = new AppUser(username, passwordEncoder.encode("U5er!Pass1"), username);
        u.setOrganisationId(org.getId());
        u = users.save(u);
        UserBranch ub = new UserBranch(u.getId(), branch, root.getId());
        ub.markDefault();
        userBranches.save(ub);
        Set<Permission> held = new HashSet<>();
        for (String code : codes) {
            held.add(permissions.findByCode(code).orElseThrow());
        }
        Role role = new Role(username.toUpperCase(java.util.Locale.ROOT), username);
        role.setPermissions(held);
        role = roles.save(role);
        testData.seedMembership(u.getUid(), company.getUid());
        setRootCtx();
        userRoleService.grant(new GrantRoleRequest(u.getUid(), role.getUid(), company.getUid(), null));
        RequestContext.clear();
        return jwtService.issueAccessToken(u, company.getId(), branch.getId()).value();
    }

    private void setCtx(Long userId, String name, boolean isRoot, Branch at) {
        RequestContext.set(new RequestContext.Principal(userId, name, isRoot, company.getId(),
                at.getId(), null));
    }

    private void setRootCtx() {
        setCtx(root.getId(), "ser_root", true, branch);
    }

    private void setCashierCtx() {
        setCtx(cashierId, "ser_cashier", false, branch);
    }
}
