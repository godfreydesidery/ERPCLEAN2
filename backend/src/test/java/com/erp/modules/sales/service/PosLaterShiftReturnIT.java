package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.cashbank.domain.dto.CreateCashBankAccountRequest;
import com.erp.modules.cashbank.domain.enums.CashBankAccountType;
import com.erp.modules.cashbank.repository.CashTransactionRepository;
import com.erp.modules.cashbank.service.CashBankAccountService;
import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.repository.ChartOfAccountRepository;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.gl.service.JournalService;
import com.erp.modules.iam.domain.dto.GrantRoleRequest;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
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
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PosExchangeDto;
import com.erp.modules.sales.domain.dto.PosExchangeRequest;
import com.erp.modules.sales.domain.dto.PosPayoutDto;
import com.erp.modules.sales.domain.dto.PosSaleLookupDto;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosSaleReturnDto;
import com.erp.modules.sales.domain.dto.PosSaleReturnRequest;
import com.erp.modules.sales.domain.dto.PosSaleReturnsDto;
import com.erp.modules.sales.domain.dto.PosSessionDto;
import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.ReconcileSessionRequest;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceLineDto;
import com.erp.modules.sales.domain.dto.UpdateSalesSettingsRequest;
import com.erp.modules.sales.domain.dto.XReadDto;
import com.erp.modules.sales.domain.dto.ZReadDto;
import com.erp.modules.sales.domain.enums.PosPayoutType;
import com.erp.modules.sales.domain.enums.PosReturnDisposition;
import com.erp.modules.sales.domain.enums.PosSaleLookupVerdict;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.modules.stock.domain.dto.CreateStockLocationRequest;
import com.erp.modules.stock.domain.dto.StockReceivedPayload;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.domain.enums.LocationType;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.modules.stock.service.StockLocationService;
import com.erp.modules.stock.service.StockReservationService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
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
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ADR-0080 against a real Postgres: items returned on a later shift, goods that come back damaged, and
 * exchanges. The same-shift rules of ADR-0072 stay in {@link PosSaleReturnServiceIT}, untouched.
 */
class PosLaterShiftReturnIT extends PostgresIntegrationTest {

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
    @Autowired private PosSaleService          saleService;
    @Autowired private PosSaleReturnService    returnService;
    @Autowired private SalesInvoiceService     invoiceService;
    @Autowired private SalesInvoiceRepository  invoiceRepo;
    @Autowired private StockOnHandRepository   stockOnHandRepo;
    @Autowired private JournalService          journalService;
    @Autowired private CashTransactionRepository cashTransactions;
    @Autowired private PosDashboardQuery       dashboardQuery;
    @Autowired private DomainEventRepository   domainEventRepo;
    @Autowired private DomainEventDispatcher   dispatcher;
    @Autowired private OutboxPublisher         outboxPublisher;
    @Autowired private TransactionTemplate     txTemplate;
    @Autowired private SalesReportQuery        salesRegister;
    @Autowired private SalesSummaryReportQuery salesSummary;
    @Autowired private ProfitabilityReportQuery profitability;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Autowired private PosExchangeService      exchangeService;
    @Autowired private SalesSettingsService    settingsService;
    @Autowired private StockLocationService    locationService;
    @Autowired private StockReservationService reservations;
    @Autowired private RoleRepository          roles;
    @Autowired private PermissionRepository    permissions;
    @Autowired private UserRoleService         userRoleService;

    private Company company;
    private Branch  branch;
    private Long    rootId;
    private Long    cashierId;
    private Long    customerId;
    private String  pcsUid;
    private String  priceListUid;
    private String  sessionUid;
    private String  cashGlCode;
    private Organisation org;
    private PosTillDto   till;
    private AppUser      supervisor;
    private ProductDto   widget;

    @BeforeEach
    void setUp() {
        testData.clearAll();

        org = organisations.save(new Organisation("POS Later IT Org"));
        company = companies.save(new Company(org, "POSLAT", "POS Return Co"));
        branch  = branches.save(new Branch(company, "PR1", "POS Return Branch"));

        AppUser root = new AppUser("posret_root", passwordEncoder.encode("R00t!Pass1"), "POS Return Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root   = users.save(root);
        rootId = root.getId();

        setRootCtx();

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        taxRateSeeder.seedDefaults(company.getId());

        var cashAccount = chartOfAccountRepo
                .findByCompanyIdAndAccountCode(company.getId(), "1000")
                .or(() -> chartOfAccountRepo.findByCompanyIdAndAccountCode(company.getId(), "1100"))
                .orElseThrow(() -> new IllegalStateException("No cash GL account seeded"));
        cashGlCode = cashAccount.getAccountCode();
        cashBankAccountService.create(new CreateCashBankAccountRequest(
                company.getUid(), null, "POS Cash", CashBankAccountType.CASH,
                null, null, null, cashAccount.getUid(), true));

        pcsUid       = unitService.create(new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces")).uid();
        priceListUid = priceListService.create(new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();

        AppUser cashier = new AppUser("posret_cashier", passwordEncoder.encode("C@sh1Pass"), "POS Return Cashier");
        cashier.setOrganisationId(org.getId());
        cashier = users.save(cashier);
        cashierId = cashier.getId();
        userBranches.save(new UserBranch(cashierId, branch, rootId));

        agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "POS Return Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.INTERNAL, cashierId));

        customerId = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Walk-In Customer",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CASH_WALK_IN, null, null, null)).id();

        till = tillService.createTill(new CreatePosTillRequest(
                company.getUid(), branch.getId(), "Till 1", null));
        setCashierCtx();
        PosSessionDto session = sessionService.openSession(
                new OpenSessionRequest(till.uid(), BigDecimal.ZERO));
        sessionUid = session.uid();

        // A real, non-root supervisor: holds the refund authority and nothing else.
        setRootCtx();
        supervisor = new AppUser("poslat_super", passwordEncoder.encode("Sup3r!Pass1"), "Shift Supervisor");
        supervisor.setOrganisationId(org.getId());
        supervisor = users.save(supervisor);
        userBranches.save(new UserBranch(supervisor.getId(), branch, rootId));
        testData.seedMembership(supervisor.getUid(), company.getUid());
        Role role = new Role("LATER_SUPERVISOR", "Later-shift supervisor");
        role.setPermissions(Set.of(permissions.findByCode("SALES.INVOICE.VOID").orElseThrow()));
        role = roles.save(role);
        setRootCtx();
        userRoleService.grant(new GrantRoleRequest(supervisor.getUid(), role.getUid(),
                company.getUid(), null));

        widget = product("Later Widget", "1000");
        receiveStock(widget, new BigDecimal("50"), new BigDecimal("500"));
        setCashierCtx();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    // ------------------------------------------------------------------------- the switch

    @Test
    void switchedOff_aClosedShiftStaysClosed_whateverTheTillSends() {
        SalesInvoiceDto sale = sell("2");
        String lineUid = lineOf(sale);
        String today = nextShift();

        for (Integer days : new Integer[] {null, 0}) {
            if (days != null) {
                returnDays(days);
            }
            setCashierCtx();
            assertThatThrownBy(() -> returnService.returnItems(sale.uid(), null,
                    later(lineUid, "1", today)))
                    .isInstanceOf(ConflictException.class)
                    .hasMessage("This sale's till session is closed. Items can only be returned while "
                            + "the session is open.");
            PosSaleReturnsDto view = returnService.listForSale(sale.uid(), today);
            assertThat(view.returnable()).isFalse();
            assertThat(view.returnBlockedReason()).startsWith("This sale's till session is closed.");
            assertThat(view.refundSessionUid()).as("the sale's own shift").isEqualTo(sessionUid);
        }
    }

    @Test
    void anOldTill_thatSendsNoSession_keepsTheSameShiftRule_evenWhenSwitchedOn() {
        returnDays(7);
        SalesInvoiceDto sale = sell("2");
        String lineUid = lineOf(sale);
        nextShift();

        assertThat(returnService.listForSale(sale.uid()).returnable()).isFalse();
        assertThatThrownBy(() -> returnService.returnItems(sale.uid(), null,
                request(lineUid, "1", supervisor.getUid())))
                .isInstanceOf(ConflictException.class)
                .hasMessageStartingWith("This sale's till session is closed.");
    }

    @Test
    void settings_absentLeavesTheDaysAlone_zeroSwitchesOff() {
        returnDays(7);
        setRootCtx();
        assertThat(settingsService.update(new UpdateSalesSettingsRequest(
                company.getUid(), false, null, null, false)).posReturnDays()).isEqualTo(7);
        returnDays(0);
        setRootCtx();
        assertThat(settingsService.getByCompanyUid(company.getUid()).posReturnDays()).isZero();
    }

    // ------------------------------------------------------------------------- later shift

    /** The whole point: money, cash-up, VAT and reports land today; yesterday stays as it was. */
    @Test
    void nextDay_refundLandsOnTodaysShift_andTheClosedShiftIsUntouched() {
        returnDays(7);
        SalesInvoiceDto sale = sell("3");
        String lineUid = lineOf(sale);
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED, sale.uid()));
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("3540"), null));
        setRootCtx();
        ZReadDto zBefore = sessionService.reconcileSession(sessionUid, new ReconcileSessionRequest("Counted again"));
        soldDaysAgo(sale, 1);
        setCashierCtx();
        String today = openShift();
        List<java.util.Map<String, Object>> rowBefore = sessionRow(sessionUid);

        // a cashier alone is refused; with a real supervisor's step-up it goes through
        assertThatThrownBy(() -> returnService.returnItems(sale.uid(), null, new PosSaleReturnRequest(
                "customer returned the goods", null, lines(lineUid, "1", null), today)))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> returnService.returnItems(sale.uid(), null, new PosSaleReturnRequest(
                "customer returned the goods", users.findById(cashierId).orElseThrow().getUid(),
                lines(lineUid, "1", null), today)))
                .as("nobody approves their own refund").isInstanceOf(ForbiddenException.class);

        PosSaleReturnsDto view = returnService.listForSale(sale.uid(), today);
        assertThat(view.returnable()).isTrue();
        assertThat(view.returnBlockedReason()).isNull();
        assertThat(view.refundSessionUid()).isEqualTo(today);
        PosSaleReturnDto ret = returnService.returnItems(sale.uid(), "later-1",
                later(lineUid, "1", today));

        assertThat(ret.sessionUid()).isEqualTo(today);
        assertThat(ret.authorisedBy()).isEqualTo("Shift Supervisor");
        assertThat(ret.grossAmount()).isEqualByComparingTo("1180");
        assertThat(returnService.listForSale(sale.uid(), today).returns()).singleElement()
                .satisfies(r -> assertThat(r.sessionUid()).isEqualTo(today));

        // today's shift paid it
        assertThat(sessionService.listPayouts(today)).singleElement().satisfies(p -> {
            assertThat(p.payoutType()).isEqualTo(PosPayoutType.REFUND);
            assertThat(p.amount()).isEqualByComparingTo("1180");
        });
        XReadDto x = xRead(today);
        assertThat(x.expectedCashAmount()).as("5000 float - 1180 refund").isEqualByComparingTo("3820");
        assertThat(x.totalSalesAmount()).isEqualByComparingTo("-1180");

        // same key: same return, one refund
        assertThat(returnService.returnItems(sale.uid(), "later-1", later(lineUid, "1", today)).uid())
                .isEqualTo(ret.uid());
        assertThat(sessionService.listPayouts(today)).hasSize(1);

        // yesterday's reconciled shift: same row, same payouts, same Z-read figures
        assertThat(sessionRow(sessionUid)).isEqualTo(rowBefore);
        assertThat(sessionPayouts()).isEmpty();
        ZReadDto zAfter = sessionService.zRead(sessionUid);
        assertThat(zAfter.totalSalesAmount()).isEqualByComparingTo(zBefore.totalSalesAmount());
        assertThat(zAfter.expectedCashAmount()).isEqualByComparingTo(zBefore.expectedCashAmount());
        assertThat(zAfter.varianceAmount()).isEqualByComparingTo(zBefore.varianceAmount());

        // stock and ledger: back at the original cost, dated today
        dispatcher.dispatchOne(pendingEvent(DomainEventType.POS_SALE_RETURNED, ret.uid()));
        assertThat(requireSoh(widget.id()).getQuantity()).isEqualByComparingTo("48");
        JournalEntryDto journal = journalService.findPostedBySource(company.getId(),
                JournalSourceType.SALES_REVERSAL, ret.uid()).orElseThrow();
        LocalDate day = LocalDate.now(ZoneId.of("Africa/Dar_es_Salaam"));
        assertThat(journal.postingDate()).isEqualTo(day);

        // VAT and register: the sale's day keeps all three, the return is today's negative
        setRootCtx();
        assertThat(invoiceService.findVatVoidSummaryForPeriod(company.getId(), day, day)
                .totalOutputVat()).isEqualByComparingTo("180");
        assertThat(invoiceService.findVatVoidSummaryForPeriod(company.getId(), day.minusDays(1),
                day.minusDays(1)).totalOutputVat()).isEqualByComparingTo("0");
        assertThat(registerQty(day.minusDays(1))).isEqualByComparingTo("3");
        assertThat(registerQty(day)).isEqualByComparingTo("-1");

        // today's shift closes to the shilling
        setCashierCtx();
        sessionService.closeSession(today, new CloseSessionRequest(new BigDecimal("3820"), null));
        setRootCtx();
        assertThat(sessionService.reconcileSession(today, new ReconcileSessionRequest("Counted again"))
                .varianceAmount()).isEqualByComparingTo("0");
    }

    @Test
    void lastAllowedDayIsAccepted_oneDayLateIsRefused() {
        returnDays(3);
        SalesInvoiceDto onTime = sell("1");
        SalesInvoiceDto late = sell("1");
        String onTimeLine = lineOf(onTime);
        String lateLine = lineOf(late);
        String today = nextShift();
        soldDaysAgo(onTime, 3);
        soldDaysAgo(late, 4);

        returnService.returnItems(onTime.uid(), null, later(onTimeLine, "1", today));
        assertThatThrownBy(() -> returnService.returnItems(late.uid(), null,
                later(lateLine, "1", today)))
                .isInstanceOf(ConflictException.class)
                .hasMessage("This sale is too old to return at the till. Items can be returned up to "
                        + "3 days after the sale.");
    }

    @Test
    void onlyTheCallersOwnOpenShift_atTheSameBranch_inTheSameCompany() {
        returnDays(7);
        SalesInvoiceDto sale = sell("2");
        String lineUid = lineOf(sale);
        String today = nextShift();

        // a supervisor may approve, but not take the cash out of someone else's drawer
        RequestContext.set(new RequestContext.Principal(supervisor.getId(), "poslat_super", false,
                company.getId(), branch.getId(), null, org.getId()));
        assertThatThrownBy(() -> returnService.returnItems(sale.uid(), null,
                later(lineUid, "1", today))).isInstanceOf(ForbiddenException.class)
                .hasMessageStartingWith("Items can only be returned on your own open till session.");
        assertThat(returnService.listForSale(sale.uid(), today).returnable()).isFalse();

        // ...but on their own shift they need no second supervisor
        setRootCtx();
        PosTillDto till2 = tillService.createTill(new CreatePosTillRequest(
                company.getUid(), branch.getId(), "Till 2", null));
        RequestContext.set(new RequestContext.Principal(supervisor.getId(), "poslat_super", false,
                company.getId(), branch.getId(), null, org.getId()));
        String own = sessionService.openSession(
                new OpenSessionRequest(till2.uid(), new BigDecimal("5000"))).uid();
        PosSaleReturnDto ret = returnService.returnItems(sale.uid(), null, new PosSaleReturnRequest(
                "customer returned the goods", null, lines(lineUid, "1", null), own));
        assertThat(ret.sessionUid()).isEqualTo(own);
        assertThat(ret.authorisedBy()).isNull();

        // another branch
        setRootCtx();
        Branch other = branches.save(new Branch(company, "PR2", "Other Branch"));
        PosTillDto till3 = tillService.createTill(new CreatePosTillRequest(
                company.getUid(), other.getId(), "Till 3", null));
        RequestContext.set(new RequestContext.Principal(
                rootId, "posret_root", true, company.getId(), other.getId(), null, org.getId()));
        String elsewhere = sessionService.openSession(
                new OpenSessionRequest(till3.uid(), BigDecimal.ZERO)).uid();
        assertThatThrownBy(() -> returnService.returnItems(sale.uid(), null,
                new PosSaleReturnRequest("wrong branch", null, lines(lineUid, "1", null), elsewhere)))
                .isInstanceOf(ConflictException.class)
                .hasMessage("This sale was made at another branch. Its items can only be returned "
                        + "there.");

        // another company: neither its session here, nor this sale from there
        Company foreign = companies.save(new Company(org, "POSLAT2", "Other Co"));
        Branch foreignBranch = branches.save(new Branch(foreign, "FB1", "Foreign Branch"));
        RequestContext.set(new RequestContext.Principal(
                rootId, "posret_root", true, foreign.getId(), foreignBranch.getId(), null, org.getId()));
        chartOfAccountService.seedDefaults(foreign.getId());
        var foreignCash = chartOfAccountRepo
                .findByCompanyIdAndAccountCode(foreign.getId(), cashGlCode).orElseThrow();
        cashBankAccountService.create(new CreateCashBankAccountRequest(
                foreign.getUid(), null, "Foreign Cash", CashBankAccountType.CASH,
                null, null, null, foreignCash.getUid(), true));
        PosTillDto foreignTill = tillService.createTill(new CreatePosTillRequest(
                foreign.getUid(), foreignBranch.getId(), "Foreign Till", null));
        String foreignSession = sessionService.openSession(
                new OpenSessionRequest(foreignTill.uid(), BigDecimal.ZERO)).uid();
        setRootCtx();
        assertThatThrownBy(() -> returnService.returnItems(sale.uid(), null,
                new PosSaleReturnRequest("wrong company", null, lines(lineUid, "1", null),
                        foreignSession)))
                .isInstanceOf(ConflictException.class)
                .hasMessageStartingWith("Your till session could not be found.");
        RequestContext.set(new RequestContext.Principal(cashierId, "posret_cashier", false,
                foreign.getId(), foreignBranch.getId(), null, org.getId()));
        assertThatThrownBy(() -> returnService.returnItems(sale.uid(), null,
                later(lineUid, "1", today))).isInstanceOf(ForbiddenException.class);

        // no open shift
        setCashierCtx();
        sessionService.closeSession(today, new CloseSessionRequest(new BigDecimal("5000"), null));
        assertThatThrownBy(() -> returnService.returnItems(sale.uid(), null,
                later(lineUid, "1", today)))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Your till session is closed. Open a till session, then return the items.");
    }

    @Test
    void twoReturnsAtOnce_onlyOneRefundsTheLastItem() throws Exception {
        returnDays(7);
        SalesInvoiceDto sale = sell("1");
        String lineUid = lineOf(sale);
        String today = nextShift();

        List<String> outcomes = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<String> attempt = () -> {
                setCashierCtx();
                try {
                    return returnService.returnItems(sale.uid(), null, later(lineUid, "1", today)).uid();
                } catch (ConflictException ex) {
                    return "refused";
                } finally {
                    RequestContext.clear();
                }
            };
            for (Future<String> f : pool.invokeAll(List.of(attempt, attempt))) {
                outcomes.add(f.get());
            }
        }
        assertThat(outcomes).filteredOn("refused"::equals).hasSize(1);
        assertThat(sessionService.listPayouts(today)).hasSize(1);
    }

    /** #487: a line rung as "5,000 worth" has a rounded quantity; giving it all back refunds it all. */
    @Test
    void everythingLeftOfALineSoldByAmount_refundsAllOfIt() {
        returnDays(7);
        setRootCtx();
        String kg = unitService.create(new CreateUnitOfMeasureRequest(
                company.getUid(), "KG", "Kilogram")).uid();
        jdbc.update("UPDATE units_of_measure SET dimension_type = 'WEIGHT' WHERE uid = ?", kg);
        ProductDto sugar = productService.create(new CreateProductRequest(
                company.getUid(), null, "Loose Sugar", null, ProductType.GOODS, true, true, kg, null,
                VatStatus.STANDARD, null, null, null, null, null, null, null, null, null));
        productService.setPrice(sugar.uid(),
                new SetProductPriceRequest(priceListUid, new MoneyDto("3100", "TZS")));
        receiveStock(sugar, new BigDecimal("50"), new BigDecimal("2000"));
        setCashierCtx();
        SalesInvoiceDto sale = saleService.processSale(null, new PosSaleRequest(sessionUid, customerId,
                null, "TZS", List.of(new PosSaleRequest.LineItem(sugar.id(),
                        unitService.getByUid(kg).id(), BigDecimal.ONE, null, null, null,
                        new BigDecimal("5000"))), null, null, null, null));
        assertThat(sale.grossTotalAmount()).isEqualByComparingTo("5000");
        SalesInvoiceLineDto line = invoiceService.listLines(sale.uid()).get(0);
        String today = nextShift();

        BigDecimal left = returnService.listForSale(sale.uid(), today).lines().get(0).qtyRemaining();
        assertThat(left).isEqualByComparingTo(line.quantity());
        PosSaleReturnDto ret = returnService.returnItems(sale.uid(), null,
                later(line.uid(), left.toPlainString(), today));
        assertThat(ret.grossAmount()).isEqualByComparingTo("5000");
        assertThat(returnService.listForSale(sale.uid(), today).returnBlockedReason())
                .isEqualTo("Every item on this sale has already been returned.");
    }

    // ------------------------------------------------------------------------- damaged goods

    @Test
    void damaged_isRefusedWithoutAQuarantineLocation_andOtherwiseLeavesTheGoodsUnsellable() {
        SalesInvoiceDto sale = sell("3");
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED, sale.uid()));
        String lineUid = lineOf(sale);
        PosSaleReturnRequest damaged = new PosSaleReturnRequest("arrived broken", supervisor.getUid(),
                lines(lineUid, "2", PosReturnDisposition.DAMAGED));

        assertThat(returnService.listForSale(sale.uid()).damagedAllowed()).isFalse();
        assertThatThrownBy(() -> returnService.returnItems(sale.uid(), null, damaged))
                .isInstanceOf(ConflictException.class)
                .hasMessageStartingWith("This branch has no quarantine location for damaged goods.");
        assertThat(sessionPayouts()).isEmpty();

        setRootCtx();
        Long quarantine = locationService.create(new CreateStockLocationRequest("QUAR", "Damaged goods",
                LocationType.QUARANTINE, branch.getUid(), false, null)).id();
        setCashierCtx();
        assertThat(returnService.listForSale(sale.uid()).damagedAllowed()).isTrue();
        PosSaleReturnDto ret = returnService.returnItems(sale.uid(), null, damaged);
        assertThat(ret.lines()).singleElement().satisfies(l ->
                assertThat(l.disposition()).isEqualTo(PosReturnDisposition.DAMAGED));
        Long event = pendingEvent(DomainEventType.POS_SALE_RETURNED, ret.uid());
        dispatcher.dispatchOne(event);
        dispatcher.dispatchOne(event);   // a redelivery changes nothing

        StockOnHand shelf = at(quarantine, false);
        StockOnHand broken = at(quarantine, true);
        assertThat(shelf.getQuantity()).isEqualByComparingTo("47");
        assertThat(shelf.getOnHandValue()).isEqualByComparingTo("23500");
        assertThat(broken.getQuantity()).isEqualByComparingTo("2");
        assertThat(broken.getOnHandValue()).isEqualByComparingTo("1000");
        var available = txTemplate.execute(s -> reservations.getAvailability(
                company.getId(), branch.getId(), widget.id()));
        assertThat(available.quantity()).as("the two damaged units are not for sale")
                .isEqualByComparingTo("47");
        // the cost came back into inventory; nothing is written off yet
        assertThat(journalService.findPostedBySource(company.getId(), JournalSourceType.COGS, ret.uid())
                .orElseThrow().totalDebit()).isEqualByComparingTo("1000");
    }

    // ------------------------------------------------------------------------- exchange

    @Test
    void exchange_cheaperEqualDearer_theDrawerMovesOnlyByTheDifference() {
        returnDays(7);
        ProductDto cheap = stocked("Cheap", "500");
        ProductDto same = stocked("Same", "1000");
        ProductDto dear = stocked("Dear", "1500");
        SalesInvoiceDto sale = sell("3");
        String lineUid = lineOf(sale);
        String today = nextShift();

        PosExchangeDto cheaper = exchangeService.exchange(sale.uid(), "ex-1",
                new PosExchangeRequest(later(lineUid, "1", today), newSale(today, cheap, null)));
        assertThat(cheaper.refundAmount()).isEqualByComparingTo("1180");
        assertThat(cheaper.newSaleTotal()).isEqualByComparingTo("590");
        assertThat(cheaper.difference()).isEqualByComparingTo("-590");
        assertThat(cheaper.cashToHand()).isEqualByComparingTo("590");
        assertThat(cheaper.itemReturn().exchangeInvoiceUid()).isEqualTo(cheaper.sale().uid());
        assertThat(expected(today)).isEqualByComparingTo("4410");

        // the same key is the same exchange: nothing moves
        PosExchangeDto replay = exchangeService.exchange(sale.uid(), "ex-1",
                new PosExchangeRequest(later(lineUid, "1", today), newSale(today, cheap, null)));
        assertThat(replay.itemReturn().uid()).isEqualTo(cheaper.itemReturn().uid());
        assertThat(replay.sale().uid()).isEqualTo(cheaper.sale().uid());
        assertThat(replay.cashToHand()).isEqualByComparingTo("590");
        assertThat(expected(today)).isEqualByComparingTo("4410");

        PosExchangeDto equal = exchangeService.exchange(sale.uid(), "ex-2",
                new PosExchangeRequest(later(lineUid, "1", today), newSale(today, same, List.of())));
        assertThat(equal.difference()).isEqualByComparingTo("0");
        assertThat(equal.cashToHand()).isEqualByComparingTo("0");
        assertThat(expected(today)).isEqualByComparingTo("4410");

        // dearer by 590: the customer hands over 1000 and gets 410 back
        PosExchangeDto dearer = exchangeService.exchange(sale.uid(), "ex-3",
                new PosExchangeRequest(later(lineUid, "1", today), newSale(today, dear,
                        List.of(tender(TenderType.CASH, "1000")))));
        assertThat(dearer.difference()).isEqualByComparingTo("590");
        assertThat(dearer.cashToHand()).isEqualByComparingTo("410");
        assertThat(expected(today)).isEqualByComparingTo("5000");
        // the receipt can tell the goods brought back (1180) from the cash handed over (1000)
        assertThat(invoiceService.listPayments(dearer.sale().uid())).singleElement().satisfies(p -> {
            assertThat(p.amount()).isEqualByComparingTo("2180");
            assertThat(p.reference()).isEqualTo("EXCHANGE 1180");
        });

        // turnover: 590 + 1180 + 1770 sold, 3540 taken back
        assertThat(xRead(today).totalSalesAmount()).isEqualByComparingTo("0");
    }

    /** A customer with an account gets change on an exchange like anyone else. */
    @Test
    void exchange_forACreditCustomer_recordsTheChange_soTheDrawerAgrees() {
        returnDays(7);
        ProductDto cheap = stocked("Cheap", "500");
        ProductDto dear = stocked("Dear", "1500");
        setRootCtx();
        customerId = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Account Customer",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT, null, null, null)).id();
        SalesInvoiceDto sale = sell("2");
        String lineUid = lineOf(sale);
        String today = nextShift();
        BigDecimal before = expected(today);

        PosExchangeDto cheaper = exchangeService.exchange(sale.uid(), "cr-1",
                new PosExchangeRequest(later(lineUid, "1", today), newSale(today, cheap, null)));
        assertThat(cheaper.cashToHand()).isEqualByComparingTo("590");
        assertThat(expected(today)).isEqualByComparingTo(before.subtract(new BigDecimal("590")));

        PosExchangeDto dearer = exchangeService.exchange(sale.uid(), "cr-2",
                new PosExchangeRequest(later(lineUid, "1", today), newSale(today, dear,
                        List.of(tender(TenderType.CASH, "1000")))));
        assertThat(dearer.cashToHand()).isEqualByComparingTo("410");
        assertThat(expected(today)).isEqualByComparingTo(before);
    }

    /** The till asks what became of an exchange whose answer it lost. */
    @Test
    void exchange_canBeLookedUpByItsReference_andAnswersWithTheNewSale() {
        returnDays(7);
        ProductDto same = stocked("Same", "1000");
        SalesInvoiceDto sale = sell("1");
        String today = nextShift();
        assertThat(saleService.lookupByIdempotencyKey("look-1").verdict())
                .isEqualTo(PosSaleLookupVerdict.NEVER_POSTED);

        PosExchangeDto done = exchangeService.exchange(sale.uid(), "look-1",
                new PosExchangeRequest(later(lineOf(sale), "1", today), newSale(today, same, null)));

        PosSaleLookupDto found = saleService.lookupByIdempotencyKey("look-1");
        assertThat(found.verdict()).isEqualTo(PosSaleLookupVerdict.POSTED);
        assertThat(found.invoiceUid()).isEqualTo(done.sale().uid());
    }

    /** Money that came in by phone does not leave as cash when the goods are simply swapped. */
    @Test
    void exchange_ofAMobileMoneySale_evenSwapMovesNoCash_andMobileCanPayOnlyTheDifference() {
        returnDays(7);
        ProductDto same = stocked("Same", "1000");
        ProductDto dear = stocked("Dear", "1500");
        SalesInvoiceDto sale = saleService.processSale(null, new PosSaleRequest(sessionUid, customerId,
                null, "TZS", List.of(new PosSaleRequest.LineItem(widget.id(), unitId(),
                        new BigDecimal("2"), null, null)),
                List.of(tender(TenderType.MOBILE_MONEY, "2360")), null, null));
        String lineUid = lineOf(sale);
        String today = nextShift();

        PosExchangeDto swap = exchangeService.exchange(sale.uid(), null,
                new PosExchangeRequest(later(lineUid, "1", today), newSale(today, same, null)));
        assertThat(swap.cashToHand()).isEqualByComparingTo("0");
        assertThat(expected(today)).isEqualByComparingTo("5000");

        assertThatThrownBy(() -> exchangeService.exchange(sale.uid(), null,
                new PosExchangeRequest(later(lineUid, "1", today), newSale(today, dear,
                        List.of(tender(TenderType.MOBILE_MONEY, "1000"))))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("more than the difference to pay (590)");
        exchangeService.exchange(sale.uid(), null, new PosExchangeRequest(later(lineUid, "1", today),
                newSale(today, dear, List.of(tender(TenderType.MOBILE_MONEY, "590")))));
        assertThat(expected(today)).as("the 590 went to the phone, not the drawer")
                .isEqualByComparingTo("5000");
    }

    @Test
    void exchange_whenTheNewSaleIsRefused_nothingIsSaved_andTheKeyCanBeUsedAgain() {
        returnDays(7);
        setRootCtx();
        ProductDto soldOut = product("Sold Out", "1000");
        ProductDto dear = stocked("Dear", "1500");
        SalesInvoiceDto sale = sell("1");
        String lineUid = lineOf(sale);
        String today = nextShift();
        long invoicesBefore = invoiceRepo.count();

        assertThatThrownBy(() -> exchangeService.exchange(sale.uid(), "ex-fail",
                new PosExchangeRequest(later(lineUid, "1", today), newSale(today, soldOut, null))))
                .as("no stock").isInstanceOf(PosSaleFlowException.class);
        assertThatThrownBy(() -> exchangeService.exchange(sale.uid(), "ex-fail",
                new PosExchangeRequest(later(lineUid, "1", today), newSale(today, dear, null))))
                .as("590 short").isInstanceOf(PosSaleFlowException.class);
        assertThatThrownBy(() -> exchangeService.exchange(sale.uid(), "ex-fail",
                new PosExchangeRequest(new PosSaleReturnRequest("no approval", null,
                        lines(lineUid, "1", null), today), newSale(today, dear, null))))
                .as("no supervisor").isInstanceOf(ForbiddenException.class);

        assertThat(sessionService.listPayouts(today)).isEmpty();
        assertThat(invoiceRepo.count()).isEqualTo(invoicesBefore);
        assertThat(returnService.listForSale(sale.uid(), today).hasReturns()).isFalse();
        assertThat(expected(today)).isEqualByComparingTo("5000");

        assertThat(exchangeService.exchange(sale.uid(), "ex-fail",
                new PosExchangeRequest(later(lineUid, "1", today), newSale(today, dear,
                        List.of(tender(TenderType.CASH, "590"))))).cashToHand())
                .isEqualByComparingTo("0");
    }

    /** Exchange is part 2, but it does not need part 1: it works on the selling shift as well. */
    @Test
    void exchange_onTheSameShift_worksWithLaterReturnsSwitchedOff_andTakesNoCreditOrGift() {
        ProductDto same = stocked("Same", "1000");
        SalesInvoiceDto sale = sell("1");
        String lineUid = lineOf(sale);
        PosSaleRequest plain = newSale(sessionUid, same, null);

        PosSaleRequest onAccount = new PosSaleRequest(plain.sessionUid(), plain.customerId(), null,
                "TZS", plain.lines(), null, null, null, null, null, null, true, null);
        assertThatThrownBy(() -> exchangeService.exchange(sale.uid(), null, new PosExchangeRequest(
                request(lineUid, "1", supervisor.getUid()), onAccount)))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> exchangeService.exchange(sale.uid(), null, new PosExchangeRequest(
                request(lineUid, "1", supervisor.getUid()), newSale(sessionUid, same,
                        List.of(tender(TenderType.COMPLIMENTARY, "100"))))))
                .isInstanceOf(ConflictException.class);

        PosExchangeDto done = exchangeService.exchange(sale.uid(), null, new PosExchangeRequest(
                request(lineUid, "1", supervisor.getUid()), plain));
        assertThat(done.itemReturn().sessionUid()).isEqualTo(sessionUid);
        assertThat(expected(sessionUid)).isEqualByComparingTo("1180");
    }

    // ------------------------------------------------------------------------- helpers

    private SalesInvoiceDto sell(String qty) {
        setCashierCtx();
        return saleService.processSale(null, cashSaleRequest(widget.id(), new BigDecimal(qty)));
    }

    private String lineOf(SalesInvoiceDto sale) {
        return invoiceService.listLines(sale.uid()).get(0).uid();
    }

    /** Closes the first shift and opens the cashier's next one, with 5000 in the drawer. */
    private String nextShift() {
        setCashierCtx();
        sessionService.closeSession(sessionUid, new CloseSessionRequest(BigDecimal.ZERO, null));
        setRootCtx();
        sessionService.reconcileSession(sessionUid, new ReconcileSessionRequest("Counted again"));
        setCashierCtx();
        return openShift();
    }

    private String openShift() {
        return sessionService.openSession(
                new OpenSessionRequest(till.uid(), new BigDecimal("5000"))).uid();
    }

    private void returnDays(int days) {
        setRootCtx();
        settingsService.update(new UpdateSalesSettingsRequest(company.getUid(), false, null, null,
                false, null, null, null, null, null, days));
        setCashierCtx();
    }

    private void soldDaysAgo(SalesInvoiceDto sale, int days) {
        jdbc.update("UPDATE sales_invoices SET finalised_at = finalised_at - make_interval(days => ?)"
                + " WHERE uid = ?", days, sale.uid());
    }

    private List<java.util.Map<String, Object>> sessionRow(String uid) {
        return jdbc.queryForList("SELECT * FROM pos_sessions WHERE uid = ?", uid);
    }

    private BigDecimal registerQty(LocalDate day) {
        return salesRegister.report(company.getId(), day, day, null, null, null, null).rows().stream()
                .filter(r -> "Later Widget".equals(r.productName())).findFirst().orElseThrow().qtySold();
    }

    private BigDecimal expected(String session) {
        return xRead(session).expectedCashAmount();
    }

    /** Read by someone who may reconcile: a cashier's own X-read hides what the drawer should hold. */
    private XReadDto xRead(String session) {
        RequestContext.Principal caller = RequestContext.get();
        setRootCtx();
        try {
            return sessionService.xRead(session);
        } finally {
            RequestContext.set(caller);
        }
    }

    /** Approved by the supervisor, paid from {@code session}. */
    private PosSaleReturnRequest later(String lineUid, String qty, String session) {
        return new PosSaleReturnRequest("customer returned the goods", supervisor.getUid(),
                lines(lineUid, qty, null), session);
    }

    private static List<PosSaleReturnRequest.LineDto> lines(String lineUid, String qty,
                                                            PosReturnDisposition disposition) {
        return List.of(new PosSaleReturnRequest.LineDto(lineUid, new BigDecimal(qty), disposition, null));
    }

    private PosSaleRequest newSale(String session, ProductDto product,
                                   List<PosSaleRequest.PosTender> extra) {
        return new PosSaleRequest(session, customerId, null, "TZS",
                List.of(new PosSaleRequest.LineItem(product.id(), unitId(), BigDecimal.ONE, null, null)),
                extra, null, null);
    }

    private static PosSaleRequest.PosTender tender(TenderType type, String amount) {
        return new PosSaleRequest.PosTender(type, new BigDecimal(amount), null, null, null, null, null);
    }

    private ProductDto product(String name, String price) {
        ProductDto p = productService.create(new CreateProductRequest(
                company.getUid(), null, name, null,
                ProductType.GOODS, true, true, pcsUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null));
        productService.setPrice(p.uid(),
                new SetProductPriceRequest(priceListUid, new MoneyDto(price, "TZS")));
        return p;
    }

    private ProductDto stocked(String name, String price) {
        setRootCtx();
        ProductDto p = product(name, price);
        receiveStock(p, new BigDecimal("10"), new BigDecimal("300"));
        setCashierCtx();
        return p;
    }

    private StockOnHand at(Long quarantineId, boolean inQuarantine) {
        return stockOnHandRepo.findByCompanyIdAndProductId(company.getId(), widget.id()).stream()
                .filter(s -> quarantineId.equals(s.getLocationId()) == inQuarantine)
                .findFirst().orElseThrow();
    }

    private List<PosPayoutDto> sessionPayouts() {
        return sessionService.listPayouts(sessionUid);
    }

    private static PosSaleReturnRequest request(String lineUid, String qty, String authoriserUid) {
        return new PosSaleReturnRequest("customer returned the goods", authoriserUid,
                List.of(new PosSaleReturnRequest.LineDto(lineUid, new BigDecimal(qty))));
    }

    private void receiveStock(ProductDto product, BigDecimal qty, BigDecimal cost) {
        StockReceivedPayload payload = new StockReceivedPayload(
                product.uid(), company.getId(), branch.getId(), Instant.now(),
                List.of(new StockReceivedPayload.LineItem(
                        product.id(), product.uid(), null, qty, cost)));
        txTemplate.execute(s -> {
            outboxPublisher.publish(DomainEventType.STOCK_RECEIVED,
                    DomainEventType.AGG_GOODS_RECEIPT, product.id(), product.uid(),
                    company.getId(), branch.getId(), payload);
            return null;
        });
        dispatcher.dispatchOne(pendingEvent(DomainEventType.STOCK_RECEIVED, product.uid()));
    }

    private Long pendingEvent(String eventType, String aggregateUid) {
        return domainEventRepo.findAll().stream()
                .filter(e -> eventType.equals(e.getEventType()))
                .filter(e -> aggregateUid.equals(e.getAggregateUid()))
                .filter(e -> DomainEventStatus.PENDING == e.getStatus())
                .reduce((a, b) -> b)
                .map(DomainEvent::getId)
                .orElseThrow(() -> new AssertionError("No PENDING event of type: " + eventType));
    }

    private StockOnHand requireSoh(Long productId) {
        return stockOnHandRepo
                .findByCompanyIdAndBranchIdAndProductId(company.getId(), branch.getId(), productId)
                .orElseThrow(() -> new AssertionError("No on-hand row for productId=" + productId));
    }

    private PosSaleRequest cashSaleRequest(Long productId, BigDecimal qty) {
        return new PosSaleRequest(
                sessionUid, customerId, null, "TZS",
                List.of(new PosSaleRequest.LineItem(productId, unitId(), qty, null, null)),
                null, BigDecimal.TEN, null, null);
    }

    private Long unitId() {
        return unitService.getByUid(pcsUid).id();
    }

    private void setRootCtx() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "posret_root", true, company.getId(), branch.getId(), null, org.getId()));
    }

    private void setCashierCtx() {
        RequestContext.set(new RequestContext.Principal(
                cashierId, "posret_cashier", false, company.getId(), branch.getId(), null, org.getId()));
    }
}
