package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import com.erp.modules.iam.service.UserRoleService;
import com.erp.modules.parties.domain.dto.CreateAgentRequest;
import com.erp.modules.parties.domain.dto.CreateCustomerRequest;
import com.erp.modules.parties.domain.enums.AgentKind;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.service.AgentService;
import com.erp.modules.parties.service.CustomerService;
import com.erp.modules.products.domain.dto.AddBarcodeRequest;
import com.erp.modules.products.domain.dto.CreateBulkPackRequest;
import com.erp.modules.products.domain.dto.CreatePriceListRequest;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.CreateUnitOfMeasureRequest;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.SetBranchMenuRequest;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.service.PriceListService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.products.service.UnitOfMeasureService;
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.PosTillHealthDto;
import com.erp.modules.sales.domain.enums.OfflinePeriodReason;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.stock.domain.dto.StockReceivedPayload;
import com.erp.platform.common.money.MoneyDto;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventDispatcher;
import com.erp.platform.events.DomainEventRepository;
import com.erp.platform.events.DomainEventStatus;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.jwt.JwtService;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * G-54 — POS lane speed, against a real Postgres and over HTTP as a non-root CASHIER: the one-trip
 * scan ({@code GET /pos/scan}), the paged offline catalogue ({@code GET /pos/catalogue}) and the
 * till sync-health view ({@code GET /pos/till-health}). Proves the JPQL of the new grouped reads,
 * the branch menu on both catalogue reads, and the gates.
 */
@AutoConfigureMockMvc
class PosLaneSpeedIT extends PostgresIntegrationTest {

    @Autowired private MockMvc mockMvc;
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

    @Autowired private PosTillService tillService;
    @Autowired private PosSessionService sessionService;
    @Autowired private PosSaleService saleService;
    @Autowired private PosOfflineSyncService offlineService;
    @Autowired private PosTillHealthService healthService;

    @Autowired private DomainEventRepository domainEventRepo;
    @Autowired private DomainEventDispatcher dispatcher;
    @Autowired private OutboxPublisher outboxPublisher;
    @Autowired private TransactionTemplate txTemplate;

    private Organisation org;
    private Company company;
    private Branch branch;
    private Branch otherBranch;
    private AppUser root;
    private AppUser cashier;
    private Long walkInId;
    private Long creditCustomerId;
    private String pcsUid;
    private String ctnUid;
    private String priceListUid;
    private PosTillDto till;
    private PosTillDto idleTill;
    private String sessionUid;
    private ProductDto bread;
    private ProductDto soap;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        permissionResolver.invalidate();

        org = organisations.save(new Organisation("Lane Speed IT Org"));
        company = companies.save(new Company(org, "LANE", "Lane Speed Co"));
        Branch b = new Branch(company, "LN1", "Lane Branch");
        b.setDefault(true);
        branch = branches.save(b);
        otherBranch = branches.save(new Branch(company, "LN2", "Other Branch"));

        root = new AppUser("lane_root", passwordEncoder.encode("R00t!Pass1"), "Lane Root");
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
        ctnUid = unitService.create(new CreateUnitOfMeasureRequest(company.getUid(), "CTN", "Carton")).uid();
        priceListUid = priceListService.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();

        bread = stocked("Bread", "BRD-01", "1000", "200");
        productService.addBarcode(bread.uid(), new AddBarcodeRequest("6001234567890", true));
        productService.addBulkPack(bread.uid(), new CreateBulkPackRequest(ctnUid, new BigDecimal("24")));
        productService.addBarcode(bread.uid(), new AddBarcodeRequest("CTN-BRD24", false, ctnUid));

        // Switched off this branch's menu (ADR-0073): still sold at the other branch.
        soap = stocked("Soap", "SOP-01", "500", "10");
        productService.addBarcode(soap.uid(), new AddBarcodeRequest("6009999999999", true));
        productService.setBranchMenu(soap.uid(),
                new SetBranchMenuRequest(branch.getUid(), false, null, null));

        cashier = users.save(newUser("lane_cashier", "Lane Cashier"));
        assignBranch(cashier);
        grantRole(cashier, "CASHIER");
        setCtx(root);
        agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "Lane Cashier Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.INTERNAL, cashier.getId()));
        walkInId = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Walk-In",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CASH_WALK_IN, null, null, null)).id();
        creditCustomerId = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Duka la Mama",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT,
                new com.erp.modules.parties.domain.dto.MoneyDto("5000", "TZS"), null, null)).id();

        till = tillService.createTill(new CreatePosTillRequest(
                company.getUid(), branch.getId(), "Till 1", null));
        till = tillService.setOfflineAllowed(till.uid(), true);
        idleTill = tillService.createTill(new CreatePosTillRequest(
                company.getUid(), branch.getId(), "Till 2", null));
        setCtx(cashier);
        sessionUid = sessionService.openSession(new OpenSessionRequest(till.uid(), BigDecimal.ZERO)).uid();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    // =========================================================================
    // GET /pos/scan
    // =========================================================================

    @Test
    void scan_barcode_returnsProductPriceAndStockInOneCall() throws Exception {
        scan("6001234567890")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.found").value(true))
                .andExpect(jsonPath("$.data.matchedBy").value("BARCODE"))
                .andExpect(jsonPath("$.data.product.uid").value(bread.uid()))
                .andExpect(jsonPath("$.data.unitUid").doesNotExist())
                .andExpect(jsonPath("$.data.packs.length()").value(1))
                .andExpect(jsonPath("$.data.price.status").value("RESOLVED"))
                .andExpect(jsonPath("$.data.price.amount").value(1000))
                .andExpect(jsonPath("$.data.stock.length()").value(1))
                .andExpect(jsonPath("$.data.stock[0].quantity").value(200));
    }

    @Test
    void scan_cartonLabel_sellsTheCartonAtTheCartonPrice() throws Exception {
        scan("CTN-BRD24")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.found").value(true))
                .andExpect(jsonPath("$.data.matchedBy").value("BARCODE"))
                .andExpect(jsonPath("$.data.unitUid").value(ctnUid))
                .andExpect(jsonPath("$.data.price.unitUid").value(ctnUid))
                .andExpect(jsonPath("$.data.price.amount").value(24000));
    }

    @Test
    void scan_productCode_matchesCaseInsensitively() throws Exception {
        scan("brd-01")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.found").value(true))
                .andExpect(jsonPath("$.data.matchedBy").value("CODE"))
                .andExpect(jsonPath("$.data.product.uid").value(bread.uid()))
                .andExpect(jsonPath("$.data.barcode").doesNotExist());
    }

    @Test
    void scan_unknownCode_isNotFoundWithoutA404() throws Exception {
        scan("4444444444444")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.found").value(false))
                .andExpect(jsonPath("$.data.product").doesNotExist())
                .andExpect(jsonPath("$.data.stock").doesNotExist());
    }

    @Test
    void scan_itemNotOnThisBranchMenu_carriesTheServersRefusal() throws Exception {
        scan("6009999999999")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.found").value(false))
                .andExpect(jsonPath("$.data.refusal").value("This item is not sold at this branch."));
        scan("SOP-01")
                .andExpect(jsonPath("$.data.found").value(false));
    }

    // =========================================================================
    // GET /pos/catalogue
    // =========================================================================

    @Test
    void catalogue_pagesThisBranchMenuWithBarcodesAndPacks() throws Exception {
        mockMvc.perform(get("/api/v1/pos/catalogue")
                        .header("Authorization", "Bearer " + cashierToken())
                        .param("companyId", company.getId().toString())
                        .param("page", "0").param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].product.uid").value(bread.uid()))
                .andExpect(jsonPath("$.data[0].barcodes.length()").value(2))
                .andExpect(jsonPath("$.data[0].packs[0].unitUid").value(ctnUid))
                .andExpect(jsonPath("$.data[0].packs[0].factorToBase").value(24))
                .andExpect(jsonPath("$.meta.totalElements").value(1));
    }

    // =========================================================================
    // GET /pos/till-health
    // =========================================================================

    @Test
    void tillHealth_showsTheOpenShiftItsLastSaleAndHeldOfflineWork() {
        saleService.processTillSale(null, new PosSaleRequest(sessionUid, walkInId, null, "TZS",
                List.of(new PosSaleRequest.LineItem(bread.id(), unitId(), BigDecimal.ONE, null, null)),
                List.of(new PosSaleRequest.PosTender(TenderType.CASH, new BigDecimal("1180"),
                        null, null, null, null, null)),
                null, null, null, null, null, false, null));
        Instant offlineFrom = Instant.now().minusSeconds(600);
        offlineService.sync(new OfflineSyncRequest(till.uid(), List.of(),
                List.of(new OfflineSyncRequest.OfflineSale(UUID.randomUUID().toString(), "OFF-T1-000001",
                        Instant.now().minusSeconds(300), sessionUid, null, creditCustomerId, "TZS",
                        List.of(new OfflineSyncRequest.Line(bread.id(), unitId(), BigDecimal.ONE,
                                new BigDecimal("1000"), false)),
                        List.of(new OfflineSyncRequest.Tender(TenderType.CASH, new BigDecimal("1180"), null)),
                        new BigDecimal("1180"), null, null)),
                List.of(new OfflineSyncRequest.OfflinePeriod(UUID.randomUUID().toString(),
                        OfflinePeriodReason.UNREACHABLE, null, offlineFrom, Instant.now().minusSeconds(60),
                        1, sessionUid, null))));

        setCtx(root);
        List<PosTillHealthDto> rows = healthService.listTillHealth(company.getId(), branch.getId());

        assertThat(rows).hasSize(2);
        PosTillHealthDto busy = rows.stream().filter(r -> r.tillUid().equals(till.uid())).findFirst().orElseThrow();
        assertThat(busy.shiftOpen()).isTrue();
        assertThat(busy.openCashierName()).isEqualTo("Lane Cashier");
        assertThat(busy.lastSaleAt()).isNotNull();
        assertThat(busy.lastSyncAt()).isNotNull();
        assertThat(busy.lastOfflineAt()).isNotNull();
        assertThat(busy.heldCount()).as("an offline sale on account is held (G-44: credit is online only)").isEqualTo(1);
        assertThat(busy.openReviewCount()).isGreaterThanOrEqualTo(1);
        assertThat(busy.lastContactAt()).isAfterOrEqualTo(busy.lastSaleAt());

        PosTillHealthDto idle = rows.stream().filter(r -> r.tillUid().equals(idleTill.uid())).findFirst().orElseThrow();
        assertThat(idle.shiftOpen()).isFalse();
        assertThat(idle.lastContactAt()).as("a till that never traded has no contact").isNull();
        assertThat(idle.openReviewCount()).isZero();
    }

    @Test
    void tillHealth_overHttp_isOnTheTillViewGate() throws Exception {
        mockMvc.perform(get("/api/v1/pos/till-health")
                        .header("Authorization", "Bearer " + cashierToken())
                        .param("companyId", company.getId().toString())
                        .param("branchId", branch.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));
    }

    // ------------------------------------------------------------------------- helpers

    private ResultActions scan(String code) throws Exception {
        return mockMvc.perform(get("/api/v1/pos/scan")
                .header("Authorization", "Bearer " + cashierToken())
                .param("companyId", company.getId().toString())
                .param("code", code)
                .param("currency", "TZS"));
    }

    private String cashierToken() {
        return jwtService.issueAccessToken(cashier, company.getId(), branch.getId()).value();
    }

    private ProductDto stocked(String name, String code, String price, String onHand) {
        setCtx(root);
        ProductDto dto = productService.create(new CreateProductRequest(
                company.getUid(), code, name, null,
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
