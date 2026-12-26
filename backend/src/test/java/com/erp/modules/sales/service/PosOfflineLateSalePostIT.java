package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erp.modules.cashbank.domain.dto.CreateCashBankAccountRequest;
import com.erp.modules.cashbank.domain.entity.CashTransaction;
import com.erp.modules.cashbank.domain.enums.CashBankAccountType;
import com.erp.modules.cashbank.domain.enums.CashTxnDirection;
import com.erp.modules.cashbank.domain.enums.CashTxnType;
import com.erp.modules.cashbank.repository.CashTransactionRepository;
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
import com.erp.modules.sales.domain.dto.CloseSessionRequest;
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PosOfflineReviewDto;
import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.ReconcileSessionRequest;
import com.erp.modules.sales.domain.dto.UpdateSalesSettingsRequest;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.enums.OfflineReviewKind;
import com.erp.modules.sales.domain.enums.OfflineReviewStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.PosOfflineReviewRepository;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.modules.stock.domain.dto.StockReceivedPayload;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.modules.gl.domain.dto.FiscalPeriodDto;
import com.erp.modules.gl.domain.dto.GlPostingExceptionDto;
import com.erp.modules.gl.service.GlPostingExceptionService;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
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
import com.erp.platform.security.jwt.JwtService;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ADR-0076 against a real Postgres: a till rings an offline sale, its shift is closed on the
 * server before the sale syncs (the drawer holding the sale's cash, so the count shows cash over),
 * the sale is HELD, and a manager's "Post sale" books it into its own shift and moves its cash out
 * of the over. Also: no over on the shift (the cash shows as short), another offline rule failing
 * on posting, and a non-root manager holding only POS.OFFLINE.REVIEW over HTTP.
 */
@AutoConfigureMockMvc
class PosOfflineLateSalePostIT extends PostgresIntegrationTest {

    private static final String CLOSED_REASON = "already closed on the server";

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
    @Autowired private CashTransactionRepository cashTxns;
    @Autowired private UnitOfMeasureService unitService;
    @Autowired private PriceListService priceListService;
    @Autowired private ProductService productService;
    @Autowired private AgentService agentService;
    @Autowired private CustomerService customerService;
    @Autowired private PosTillService tillService;
    @Autowired private PosSessionService sessionService;
    @Autowired private PosOfflineSyncService offlineService;
    @Autowired private SalesSettingsService salesSettingsService;
    @Autowired private SalesInvoiceRepository invoiceRepo;
    @Autowired private SalesInvoiceService salesInvoiceService;
    @Autowired private GlPostingExceptionService postingExceptions;
    @Autowired private PosSessionRepository sessionRepo;
    @Autowired private PosOfflineReviewRepository reviewRepo;
    @Autowired private StockOnHandRepository stockOnHandRepo;
    @Autowired private DomainEventRepository domainEventRepo;
    @Autowired private DomainEventDispatcher dispatcher;
    @Autowired private OutboxPublisher outboxPublisher;
    @Autowired private TransactionTemplate txTemplate;
    @Autowired private JdbcTemplate jdbc;

    private Organisation org;
    private Company company;
    private Branch branch;
    private AppUser root;
    private Long cashierId;
    private Long customerId;
    private String pcsUid;
    private String priceListUid;
    private PosTillDto till;
    private String sessionUid;
    private Long cashAcct;
    private Long overAcct;
    private Long shortAcct;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        permissionResolver.invalidate();
        org = organisations.save(new Organisation("Late Sale IT Org"));
        company = companies.save(new Company(org, "LATE", "Late Sale Co"));
        Branch b = new Branch(company, "LS1", "Late Branch");
        b.setDefault(true);
        branch = branches.save(b);

        root = new AppUser("late_root", passwordEncoder.encode("R00t!Pass1"), "Late Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root = users.save(root);
        setRootCtx();

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        taxRateSeeder.seedDefaults(company.getId());
        txTemplate.execute(s -> {
            cashAcct = glConfigResolver.resolve(company.getId(), GlConfigKey.CASH).getId();
            overAcct = glConfigResolver.resolve(company.getId(), GlConfigKey.POS_CASH_OVER).getId();
            shortAcct = glConfigResolver.resolve(company.getId(), GlConfigKey.POS_CASH_SHORT).getId();
            return null;
        });
        String cashGlUid = jdbc.queryForObject(
                "SELECT uid FROM chart_of_accounts WHERE id = ?", String.class, cashAcct);
        // The till drawer's cash book account sits on the CASH mapping, so the cash book mirrors
        // both the sale's tender and the reclass.
        cashBankAccountService.create(new CreateCashBankAccountRequest(
                company.getUid(), null, "POS Cash", CashBankAccountType.CASH,
                null, null, null, cashGlUid, true));
        pcsUid = unitService.create(new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces")).uid();
        priceListUid = priceListService.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();

        AppUser cashier = new AppUser("late_cashier", passwordEncoder.encode("C@sh1Pass"), "Late Cashier");
        cashier.setOrganisationId(org.getId());
        cashierId = users.save(cashier).getId();
        userBranches.save(new UserBranch(cashierId, branch, root.getId()));
        agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "Cashier Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.INTERNAL, cashierId));
        customerId = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Walk-In",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CASH_WALK_IN, null, null, null)).id();
        salesSettingsService.update(new UpdateSalesSettingsRequest(
                company.getUid(), false, null, "TZS", false));

        till = tillService.createTill(new CreatePosTillRequest(company.getUid(), branch.getId(), "Till 1", null));
        till = tillService.setOfflineAllowed(till.uid(), true);
        setCashierCtx();
        sessionUid = sessionService.openSession(new OpenSessionRequest(till.uid(), BigDecimal.ZERO)).uid();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void heldSaleOfAClosedShift_isBookedIntoItsShift_andItsCashLeavesCashOver() {
        ProductDto bread = stocked("Bread", "1000", "20");
        Instant soldAt = Instant.now().minus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        // 10 x 1,000 + 18% VAT = 11,800, paid in cash.
        var sale = sale("OFF-T1-000101", soldAt, bread, "10", "1000", "11800");

        // The shift is closed (and settled) with the sale's cash in the drawer: 11,800 over.
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("11800"), null));
        setRootCtx();
        sessionService.reconcileSession(sessionUid, new ReconcileSessionRequest("Counted again"));
        drainOutbox();
        assertThat(net(overAcct)).as("the over posted at reconcile").isEqualByComparingTo("-11800");

        // Then the sale syncs: held, nothing booked.
        setCashierCtx();
        var held = offlineService.sync(batch(sale)).sales().get(0);
        assertThat(held.status()).isEqualTo("HELD");
        assertThat(held.message()).contains(CLOSED_REASON);
        assertThat(invoiceRepo.findAll()).isEmpty();

        setRootCtx();
        PosOfflineReviewDto row = openHeldRow();
        assertThat(row.postable()).isTrue();
        assertThat(row.heldCashAmount()).isEqualByComparingTo("11800");
        assertThat(row.sessionNumber()).isNotBlank();

        var posted = offlineService.postHeldSale(row.uid());
        drainOutbox();

        // One invoice, in its own shift, at the time it was sold.
        assertThat(invoiceRepo.findAll()).singleElement().satisfies(inv -> {
            assertThat(inv.getInvoiceNumber()).isEqualTo(posted.invoiceNumber());
            assertThat(inv.getPosSessionId()).isEqualTo(session().getId());
            assertThat(inv.getFinalisedAt()).isEqualTo(soldAt);
            assertThat(inv.getSyncedAt()).isAfter(session().getClosedAt());
            assertThat(inv.getGrossTotalAmount()).isEqualByComparingTo("11800");
        });
        assertThat(posted.cashReclassAmount()).isEqualByComparingTo("11800");
        assertThat(posted.fromCashOverAmount()).isEqualByComparingTo("11800");
        assertThat(posted.toCashShortAmount()).isEqualByComparingTo("0");
        assertThat(posted.glPending()).isFalse();

        // Stock issued.
        assertThat(onHand(bread)).isEqualByComparingTo("10");

        // GL: every journal balances; the over is gone, the revenue and VAT are booked, and Cash
        // is exactly what was counted.
        assertThat(unbalancedEntries()).isEmpty();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM journal_entries
                WHERE company_id = ? AND source_type = 'POS_VARIANCE' AND source_ref = ?""",
                Long.class, company.getId(), posted.invoiceUid())).isEqualTo(1L);
        assertThat(net(overAcct)).as("cash over reclassed to zero").isEqualByComparingTo("0");
        assertThat(net(cashAcct)).as("cash = counted").isEqualByComparingTo("11800");
        assertThat(salesRevenueAndVat()).isEqualByComparingTo("-11800");

        // Cash book: the sale's tender in, the reclass out — nets to zero for this sale.
        List<CashTransaction> rows = cashTxns.findByCompanyIdAndSourceRef(company.getId(), posted.invoiceUid());
        assertThat(rows).extracting(CashTransaction::getTxnType)
                .containsExactlyInAnyOrder(CashTxnType.SALE_TENDER, CashTxnType.POS_VARIANCE);
        assertThat(rows.stream().map(t -> t.getDirection() == CashTxnDirection.IN
                        ? t.getAmount() : t.getAmount().negate())
                .reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("0");

        // The review row: acknowledged, pointing at the invoice by its note; no invoice id (CHECK).
        var review = reviewRepo.findByUid(row.uid()).orElseThrow();
        assertThat(review.getStatus()).isEqualTo(OfflineReviewStatus.ACKNOWLEDGED);
        assertThat(review.getAcknowledgeNote()).isEqualTo("Posted as " + posted.invoiceNumber());
        assertThat(review.getSalesInvoiceId()).isNull();

        // The shift report: one late sale, its cash, and no over left once it is explained.
        var late = sessionService.getSessionByUid(sessionUid).lateSyncedSales();
        assertThat(late).isNotNull();
        assertThat(late.count()).isEqualTo(1);
        assertThat(late.grossTotalAmount()).isEqualByComparingTo("11800");
        assertThat(late.cashAmount()).isEqualByComparingTo("11800");
        assertThat(late.adjustedVarianceAmount()).isEqualByComparingTo("0");
        assertThat(sessionService.getSessionByUid(sessionUid).varianceAmount())
                .as("the counted figures stand").isEqualByComparingTo("11800");
        assertThat(sessionService.sessionReport(sessionUid).lateSyncedSales())
                .as("the Session Report carries the same line").isEqualTo(late);

        // A second press is refused; the till sending it again gets the same invoice back.
        assertThatThrownBy(() -> offlineService.postHeldSale(row.uid()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already been dealt with");
        setCashierCtx();
        var again = offlineService.sync(batch(sale)).sales().get(0);
        assertThat(again.status()).isEqualTo("ALREADY_POSTED");
        assertThat(again.invoiceUid()).isEqualTo(posted.invoiceUid());
        assertThat(invoiceRepo.findAll()).hasSize(1);
    }

    @Test
    void noOverOnTheShift_theCashShowsAsShort() {
        ProductDto milk = stocked("Milk", "500", "10");
        var sale = sale("OFF-T1-000102", Instant.now().minusSeconds(3600), milk, "2", "500", "1180");

        // Closed with nothing counted beyond expected: no over (and not reconciled yet).
        sessionService.closeSession(sessionUid, new CloseSessionRequest(BigDecimal.ZERO, null));
        offlineService.sync(batch(sale));

        setRootCtx();
        var posted = offlineService.postHeldSale(openHeldRow().uid());
        drainOutbox();

        assertThat(posted.fromCashOverAmount()).isEqualByComparingTo("0");
        assertThat(posted.toCashShortAmount()).isEqualByComparingTo("1180");
        assertThat(unbalancedEntries()).isEmpty();
        assertThat(net(shortAcct)).as("money never in the drawer shows as a shortage")
                .isEqualByComparingTo("1180");
        assertThat(net(cashAcct)).as("cash = counted (nothing)").isEqualByComparingTo("0");
        var late = sessionService.getSessionByUid(sessionUid).lateSyncedSales();
        assertThat(late.adjustedVarianceAmount()).isEqualByComparingTo("-1180");
    }

    @Test
    void anotherOfflineRuleFailingOnPosting_isRefusedWithItsReason_andNothingIsBooked() {
        ProductDto tea = stocked("Tea", "800", "10");
        var sale = sale("OFF-T1-000103", Instant.now().minusSeconds(600), tea, "1", "800", "944");
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("944"), null));
        offlineService.sync(batch(sale));

        setRootCtx();
        tillService.setOfflineAllowed(till.uid(), false);
        String rowUid = openHeldRow().uid();

        assertThatThrownBy(() -> offlineService.postHeldSale(rowUid))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("not allowed to sell offline");
        assertThat(invoiceRepo.findAll()).isEmpty();
        assertThat(reviewRepo.findByUid(rowUid).orElseThrow().getStatus())
                .isEqualTo(OfflineReviewStatus.OPEN);
    }

    @Test
    void aHeldSaleWhoseShiftIsStillOpen_isNotPostable() {
        setRootCtx();
        tillService.setOfflineAllowed(till.uid(), false);
        setCashierCtx();
        ProductDto bun = stocked("Bun", "300", "10");
        offlineService.sync(batch(sale("OFF-T1-000104", Instant.now().minusSeconds(60), bun, "1", "300", "354")));

        setRootCtx();
        PosOfflineReviewDto row = openHeldRow();
        assertThat(row.postable()).isFalse();
        assertThatThrownBy(() -> offlineService.postHeldSale(row.uid()))
                .isInstanceOf(ConflictException.class)
                .hasMessage(PosOfflineSyncServiceImpl.NOT_POSTABLE);
    }

    @Test
    void aNonRootManagerWithOfflineReview_canPostOverHttp_andOneWithoutItCannot() throws Exception {
        ProductDto soap = stocked("Soap", "1000", "10");
        var sale = sale("OFF-T1-000105", Instant.now().minusSeconds(900), soap, "1", "1000", "1180");
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("1180"), null));
        offlineService.sync(batch(sale));
        setRootCtx();
        String rowUid = openHeldRow().uid();

        AppUser clerk = branchUser("late_clerk");
        mockMvc.perform(post("/api/v1/pos/offline-reviews/uid/{uid}/post", rowUid)
                        .header("Authorization", "Bearer " + token(clerk)))
                .andExpect(status().isForbidden());

        AppUser manager = branchUser("late_manager");
        Permission review = permissions.findByCode("POS.OFFLINE.REVIEW").orElseThrow();
        Role role = new Role("LATE_REVIEWER", "Late reviewer");
        role.setPermissions(Set.of(review));
        role = roles.save(role);
        testData.seedMembership(manager.getUid(), company.getUid());
        setRootCtx();
        userRoleService.grant(new GrantRoleRequest(manager.getUid(), role.getUid(), company.getUid(), null));
        RequestContext.clear();

        mockMvc.perform(post("/api/v1/pos/offline-reviews/uid/{uid}/post", rowUid)
                        .header("Authorization", "Bearer " + token(manager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.invoiceNumber").isString())
                .andExpect(jsonPath("$.data.review.status").value("ACKNOWLEDGED"))
                .andExpect(jsonPath("$.data.cashReclassAmount").isNumber());
        mockMvc.perform(post("/api/v1/pos/offline-reviews/uid/{uid}/post", rowUid)
                        .header("Authorization", "Bearer " + token(manager)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0]").value("This held sale has already been dealt with."));
        assertThat(invoiceRepo.findAll()).hasSize(1);
        assertThat(reviewRepo.findByUid(rowUid).orElseThrow().getAcknowledgedBy())
                .isEqualTo(manager.getId());
    }

    // ------------------------------------------------------------------------- helpers

    // G-15: voiding a late sale reverses its cash reclass, so Cash and cash over/short return to
    // what was counted and the shift's late-sales figures agree with the ledger.
    @Test
    void voidingTheLateSale_reversesItsCashReclass_andTheFiguresAgree() {
        ProductDto bread = stocked("Bread", "1000", "20");
        var sale = sale("OFF-T1-000103", Instant.now().minus(2, ChronoUnit.HOURS), bread,
                "10", "1000", "11800");
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("11800"), null));
        setRootCtx();
        sessionService.reconcileSession(sessionUid, new ReconcileSessionRequest("Counted again"));
        drainOutbox();
        setCashierCtx();
        offlineService.sync(batch(sale));
        setRootCtx();
        var posted = offlineService.postHeldSale(openHeldRow().uid());
        drainOutbox();
        assertThat(net(overAcct)).isEqualByComparingTo("0");

        salesInvoiceService.voidInvoice(posted.invoiceUid(), new VoidInvoiceRequest("customer cancelled", null));
        drainOutbox();

        // Two POS_VARIANCE journals for the sale (the reclass and its reversal); all balanced.
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM journal_entries
                WHERE company_id = ? AND source_type = 'POS_VARIANCE' AND source_ref = ?""",
                Long.class, company.getId(), posted.invoiceUid())).isEqualTo(2L);
        assertThat(unbalancedEntries()).isEmpty();
        assertThat(net(overAcct)).as("the shift's over is back").isEqualByComparingTo("-11800");
        assertThat(net(cashAcct)).as("cash is still exactly what was counted").isEqualByComparingTo("11800");
        assertThat(jdbc.queryForObject("""
                SELECT COALESCE(SUM(l.debit_amount - l.credit_amount), 0)
                FROM journal_lines l JOIN journal_entries e ON e.id = l.entry_id
                WHERE l.company_id = ? AND e.source_type IN ('SALES', 'SALES_REVERSAL')
                  AND l.account_id NOT IN (?, ?, ?)""",
                BigDecimal.class, company.getId(), cashAcct, overAcct, shortAcct))
                .as("the sale is cancelled: revenue and VAT net to zero").isEqualByComparingTo("0");

        // Cash book: tender in, reclass out, refund out, reclass reversal in - nets to zero.
        List<CashTransaction> rows = cashTxns.findByCompanyIdAndSourceRef(company.getId(), posted.invoiceUid());
        assertThat(rows).extracting(CashTransaction::getTxnType).containsExactlyInAnyOrder(
                CashTxnType.SALE_TENDER, CashTxnType.POS_VARIANCE, CashTxnType.SALE_REFUND,
                CashTxnType.POS_VARIANCE);
        assertThat(rows.stream().map(t -> t.getDirection() == CashTxnDirection.IN
                        ? t.getAmount() : t.getAmount().negate())
                .reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("0");

        // The shift: no late sale any more, counted variance untouched, nothing left to explain.
        assertThat(sessionService.getSessionByUid(sessionUid).lateSyncedSales()).isNull();
        assertThat(sessionService.getSessionByUid(sessionUid).varianceAmount())
                .isEqualByComparingTo("11800");
    }

    // G-15: a reclass that waited in Posting Exceptions (closed period) reaches the cash book
    // when it is re-posted.
    @Test
    void reclassHeldInAClosedPeriod_reachesTheCashBookWhenRePosted() {
        ProductDto bread = stocked("Bread", "1000", "20");
        var sale = sale("OFF-T1-000104", Instant.now().minus(2, ChronoUnit.HOURS), bread,
                "10", "1000", "11800");
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("11800"), null));
        setRootCtx();
        sessionService.reconcileSession(sessionUid, new ReconcileSessionRequest("Counted again"));
        drainOutbox();
        setCashierCtx();
        offlineService.sync(batch(sale));
        setRootCtx();
        LocalDate today = LocalDate.now(com.erp.platform.common.time.BusinessZone.DEFAULT);
        FiscalPeriodDto period = fiscalCalendarService.listPeriods(company.getId()).stream()
                .filter(p -> !today.isBefore(p.startDate()) && !today.isAfter(p.endDate()))
                .findFirst().orElseThrow();
        fiscalCalendarService.closePeriod(period.uid());

        var posted = offlineService.postHeldSale(openHeldRow().uid());
        assertThat(posted.glPending()).isTrue();
        fiscalCalendarService.reopenPeriod(period.uid());
        drainOutbox();     // the sale's own journal and tender row

        GlPostingExceptionDto ex = postingExceptions.list(company.getId(), "POS_VARIANCE", null, null,
                        false, PageRequest.of(0, 20)).getContent()
                .stream().filter(e -> posted.invoiceUid().equals(e.sourceRef())).findFirst().orElseThrow();
        assertThat(cashTxns.findByCompanyIdAndSourceRef(company.getId(), posted.invoiceUid()))
                .extracting(CashTransaction::getTxnType).containsExactly(CashTxnType.SALE_TENDER);

        assertThat(postingExceptions.repost(company.getId(), ex.uid(), null).outcome())
                .isEqualTo("REPOSTED");
        drainOutbox();     // GL.SALE.REPOSTED -> cash book

        List<CashTransaction> rows = cashTxns.findByCompanyIdAndSourceRef(company.getId(), posted.invoiceUid());
        assertThat(rows).extracting(CashTransaction::getTxnType)
                .containsExactlyInAnyOrder(CashTxnType.SALE_TENDER, CashTxnType.POS_VARIANCE);
        assertThat(rows.stream().map(t -> t.getDirection() == CashTxnDirection.IN
                        ? t.getAmount() : t.getAmount().negate())
                .reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("0");
        assertThat(net(cashAcct)).isEqualByComparingTo("11800");
    }

    // G-15: the reclass is still waiting in Posting Exceptions (closed period) when the sale is
    // voided. No reclass may ever be booked for the voided sale: the void closes the exception as
    // "not needed", and a re-post (also of an exception a void did not close) posts nothing.
    @Test
    void reclassPendingInAClosedPeriod_thenSaleVoided_isNeverBooked() {
        ProductDto bread = stocked("Bread", "1000", "20");
        var sale = sale("OFF-T1-000105", Instant.now().minus(2, ChronoUnit.HOURS), bread,
                "10", "1000", "11800");
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("11800"), null));
        setRootCtx();
        sessionService.reconcileSession(sessionUid, new ReconcileSessionRequest("Counted again"));
        drainOutbox();
        setCashierCtx();
        offlineService.sync(batch(sale));
        setRootCtx();
        BigDecimal cashBefore = net(cashAcct);
        BigDecimal overBefore = net(overAcct);
        LocalDate today = LocalDate.now(com.erp.platform.common.time.BusinessZone.DEFAULT);
        FiscalPeriodDto period = fiscalCalendarService.listPeriods(company.getId()).stream()
                .filter(p -> !today.isBefore(p.startDate()) && !today.isAfter(p.endDate()))
                .findFirst().orElseThrow();
        fiscalCalendarService.closePeriod(period.uid());
        var posted = offlineService.postHeldSale(openHeldRow().uid());
        assertThat(posted.glPending()).isTrue();
        fiscalCalendarService.reopenPeriod(period.uid());
        drainOutbox();     // the sale's own journal and tender row

        GlPostingExceptionDto pending = postingExceptions.list(company.getId(), "POS_VARIANCE", null,
                        null, false, PageRequest.of(0, 20)).getContent().stream()
                .filter(e -> posted.invoiceUid().equals(e.sourceRef())).findFirst().orElseThrow();

        salesInvoiceService.voidInvoice(posted.invoiceUid(),
                new VoidInvoiceRequest("customer cancelled", null));
        drainOutbox();

        // The void closed the pending reclass without posting it, with a user-safe explanation.
        GlPostingExceptionDto closed = postingExceptions.list(company.getId(), "POS_VARIANCE", null,
                        null, true, PageRequest.of(0, 20)).getContent().stream()
                .filter(e -> pending.uid().equals(e.uid())).findFirst().orElseThrow();
        assertThat(closed.status()).isEqualTo("RESOLVED");
        assertThat(closed.outcome()).isEqualTo("NOT_NEEDED");
        assertThat(closed.reason()).contains("was voided").doesNotContain("Exception");
        assertThat(closed.journalEntryUid()).isNull();
        assertThat(postingExceptions.list(company.getId(), "POS_VARIANCE", null, null, false,
                PageRequest.of(0, 20)).getContent()).noneMatch(e -> pending.uid().equals(e.uid()));
        assertThatThrownBy(() -> postingExceptions.repost(company.getId(), pending.uid(), null))
                .isInstanceOf(com.erp.platform.common.api.ConflictException.class);

        // An exception a void did not close (recorded before this fix) is closed by the re-post.
        jdbc.update("DELETE FROM audit_logs WHERE action = 'GL.POSTING.RESOLVED' AND target_uid = ?",
                pending.uid());
        assertThat(postingExceptions.repost(company.getId(), pending.uid(), null).outcome())
                .isEqualTo("NOT_NEEDED");
        drainOutbox();

        // No reclass journal, ever; cash and over/short exactly as before the sale; cash book nets 0.
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM journal_entries
                WHERE company_id = ? AND source_type = 'POS_VARIANCE' AND source_ref = ?""",
                Long.class, company.getId(), posted.invoiceUid())).isZero();
        assertThat(net(cashAcct)).isEqualByComparingTo(cashBefore);
        assertThat(net(overAcct)).isEqualByComparingTo(overBefore);
        List<CashTransaction> rows = cashTxns.findByCompanyIdAndSourceRef(company.getId(), posted.invoiceUid());
        assertThat(rows).extracting(CashTransaction::getTxnType)
                .containsExactlyInAnyOrder(CashTxnType.SALE_TENDER, CashTxnType.SALE_REFUND);
        assertThat(rows.stream().map(t -> t.getDirection() == CashTxnDirection.IN
                        ? t.getAmount() : t.getAmount().negate())
                .reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("0");
        assertThat(unbalancedEntries()).isEmpty();
    }

    private PosOfflineReviewDto openHeldRow() {
        return offlineService.listReviews(OfflineReviewStatus.OPEN, 0, 20).getContent().stream()
                .filter(r -> r.kind() == OfflineReviewKind.HELD)
                .findFirst().orElseThrow();
    }

    private PosSession session() {
        return sessionRepo.findByUid(sessionUid).orElseThrow();
    }

    private OfflineSyncRequest batch(OfflineSyncRequest.OfflineSale sale) {
        return new OfflineSyncRequest(till.uid(), List.of(), List.of(sale), List.of());
    }

    private OfflineSyncRequest.OfflineSale sale(String number, Instant soldAt, ProductDto p,
                                                String qty, String price, String gross) {
        return new OfflineSyncRequest.OfflineSale(UUID.randomUUID().toString(), number, soldAt,
                sessionUid, null, customerId, "TZS",
                List.of(new OfflineSyncRequest.Line(p.id(), unitService.getByUid(pcsUid).id(),
                        new BigDecimal(qty), new BigDecimal(price), false)),
                List.of(new OfflineSyncRequest.Tender(TenderType.CASH, new BigDecimal(gross), null)),
                new BigDecimal(gross), null, null);
    }

    /** Net debit balance of an account (negative = credit balance). */
    private BigDecimal net(Long accountId) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(debit_amount - credit_amount), 0) FROM journal_lines
                WHERE company_id = ? AND account_id = ?""",
                BigDecimal.class, company.getId(), accountId);
    }

    /** Net of every account other than cash and the over/short accounts — revenue and VAT here. */
    private BigDecimal salesRevenueAndVat() {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(l.debit_amount - l.credit_amount), 0)
                FROM journal_lines l JOIN journal_entries e ON e.id = l.entry_id
                WHERE l.company_id = ? AND e.source_type = 'SALES'
                  AND l.account_id NOT IN (?, ?, ?)""",
                BigDecimal.class, company.getId(), cashAcct, overAcct, shortAcct);
    }

    private List<Long> unbalancedEntries() {
        return jdbc.queryForList("""
                SELECT entry_id FROM journal_lines WHERE company_id = ?
                GROUP BY entry_id HAVING SUM(debit_amount) <> SUM(credit_amount)""",
                Long.class, company.getId());
    }

    private BigDecimal onHand(ProductDto p) {
        return stockOnHandRepo.findByCompanyIdAndBranchIdAndProductId(company.getId(), branch.getId(), p.id())
                .map(StockOnHand::getQuantity).orElse(BigDecimal.ZERO);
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

    private AppUser branchUser(String username) {
        AppUser u = new AppUser(username, passwordEncoder.encode("U5er!Pass1"), username);
        u.setOrganisationId(org.getId());
        u = users.save(u);
        UserBranch ub = new UserBranch(u.getId(), branch, root.getId());
        ub.markDefault();
        userBranches.save(ub);
        return u;
    }

    private String token(AppUser user) {
        return jwtService.issueAccessToken(user, company.getId(), branch.getId()).value();
    }

    /** A priced, stocked GOODS product. */
    private ProductDto stocked(String name, String price, String onHand) {
        setRootCtx();
        ProductDto dto = productService.create(new CreateProductRequest(
                company.getUid(), null, name, null,
                ProductType.GOODS, true, true, pcsUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null));
        productService.setPrice(dto.uid(), new SetProductPriceRequest(priceListUid, new MoneyDto(price, "TZS")));
        ProductDto product = productService.getByUid(dto.uid());
        StockReceivedPayload payload = new StockReceivedPayload(
                product.uid(), company.getId(), branch.getId(), Instant.now(),
                List.of(new StockReceivedPayload.LineItem(product.id(), product.uid(), null,
                        new BigDecimal(onHand), new BigDecimal("100"))));
        txTemplate.execute(s -> {
            outboxPublisher.publish(DomainEventType.STOCK_RECEIVED, DomainEventType.AGG_GOODS_RECEIPT,
                    product.id(), product.uid(), company.getId(), branch.getId(), payload);
            return null;
        });
        Long eventId = domainEventRepo.findAll().stream()
                .filter(e -> DomainEventType.STOCK_RECEIVED.equals(e.getEventType()))
                .filter(e -> product.uid().equals(e.getAggregateUid()))
                .filter(e -> DomainEventStatus.PENDING == e.getStatus())
                .map(DomainEvent::getId).reduce((a, b) -> b).orElseThrow();
        dispatcher.dispatchOne(eventId);
        setCashierCtx();
        return product;
    }

    private void setRootCtx() {
        RequestContext.set(new RequestContext.Principal(
                root.getId(), "late_root", true, company.getId(), branch.getId(), null));
    }

    private void setCashierCtx() {
        RequestContext.set(new RequestContext.Principal(
                cashierId, "late_cashier", false, company.getId(), branch.getId(), null));
    }
}
