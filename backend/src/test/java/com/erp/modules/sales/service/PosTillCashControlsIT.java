package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erp.modules.cashbank.domain.dto.CreateCashBankAccountRequest;
import com.erp.modules.cashbank.domain.dto.OpenCashCountRequest;
import com.erp.modules.cashbank.domain.dto.RecordBankDepositRequest;
import com.erp.modules.cashbank.domain.dto.RecordDenominationsRequest;
import com.erp.modules.cashbank.domain.enums.CashBankAccountType;
import com.erp.modules.cashbank.domain.enums.CashCountStatus;
import com.erp.modules.cashbank.service.BankDepositService;
import com.erp.modules.cashbank.service.CashBankAccountService;
import com.erp.modules.cashbank.service.CashCountService;
import com.erp.modules.gl.domain.dto.CreateAccountRequest;
import com.erp.modules.gl.domain.enums.AccountType;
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
import com.erp.modules.sales.domain.dto.PosPayoutRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosSessionDto;
import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.ReconcileSessionRequest;
import com.erp.modules.sales.domain.dto.SafeCashRequest;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.SessionCountWarningDto;
import com.erp.modules.sales.domain.dto.UpdatePosTillRequest;
import com.erp.modules.sales.domain.dto.UpdateSalesSettingsRequest;
import com.erp.modules.sales.domain.dto.XReadDto;
import com.erp.modules.sales.domain.enums.PosPayoutType;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.stock.domain.dto.StockReceivedPayload;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.money.MoneyDto;
import com.erp.platform.common.time.CompanyCalendar;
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
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ADR-0084 A: safe drops, float top-ups, counted money, reconciling and bank deposits, end to end
 * against a real Postgres. 1,000 ex-VAT = 1,180 gross; every shift opens with a float of 500.
 */
@AutoConfigureMockMvc
class PosTillCashControlsIT extends PostgresIntegrationTest {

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

    @Autowired private JdbcTemplate jdbc;
    @Autowired private SalesSettingsService salesSettings;
    @Autowired private BankDepositService deposits;
    @Autowired private CashCountService cashCounts;
    @Autowired private CompanyCalendar calendar;
    @Autowired private PosTillService tillService;
    @Autowired private PosSessionService sessionService;
    @Autowired private PosSaleService saleService;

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
    private String pcsUid;
    private String priceListUid;
    private PosTillDto till;
    private String sessionUid;
    private ProductDto bread;
    private AppUser accountant;
    private String branchBankUid;
    private String safeUid;
    private String tillCashUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        permissionResolver.invalidate();

        org = organisations.save(new Organisation("Till Cash IT Org"));
        company = companies.save(new Company(org, "TCASH", "Till Cash Co"));
        Branch b = new Branch(company, "TC1", "Till Cash Branch");
        b.setDefault(true);
        branch = branches.save(b);

        root = new AppUser("tcash_root", passwordEncoder.encode("R00t!Pass1"), "Credit Root");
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
        tillCashUid = cashBankAccountService.create(new CreateCashBankAccountRequest(
                company.getUid(), null, "Till Cash", CashBankAccountType.CASH,
                null, null, null, cashGlUid, true)).uid();

        pcsUid = unitService.create(new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces")).uid();
        priceListUid = priceListService.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();
        bread = stocked("Bread", "1000", "200");

        cashier = users.save(newUser("tcash_cashier", "Till Cashier"));
        assignBranch(cashier);
        grantRole(cashier, "CASHIER");
        manager = users.save(newUser("tcash_manager", "Shop Manager"));
        assignBranch(manager);
        grantRole(manager, "BRANCH_MANAGER");
        accountant = users.save(newUser("tcash_accountant", "Shop Accountant"));
        assignBranch(accountant);
        grantRole(accountant, "ACCOUNTANT");
        setCtx(root);
        branchBankUid = bankAccount("1130", "Branch bank");
        safeUid = cashBankAccountService.create(new CreateCashBankAccountRequest(company.getUid(), null,
                "Shop safe", CashBankAccountType.CASH, null, null, null,
                chartOfAccountService.create(new CreateAccountRequest(company.getUid(), "1140",
                        "Shop safe", AccountType.ASSET)).uid(), false)).uid();
        agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "Till Cashier Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.INTERNAL, cashier.getId()));

        walkInId = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Walk-In",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CASH_WALK_IN, null, null, null)).id();
        till = tillService.createTill(new CreatePosTillRequest(
                company.getUid(), branch.getId(), "Till 1", null, safeUid));
        setCtx(cashier);
        sessionUid = sessionService.openSession(new OpenSessionRequest(till.uid(), new BigDecimal("500"))).uid();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void dropAndTopUp_moveMoneyOnce_andTheExpectedCashFollows() throws Exception {
        sell(tender(TenderType.CASH, "1180"));
        sell(tender(TenderType.CARD, "1180"));

        // The same key twice: one movement, the same answer.
        String first = move("safe-drops", "k1", "600", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.payoutType").value("SAFE_DROP"))
                .andReturn().getResponse().getContentAsString();
        String again = move("safe-drops", "k1", "600", null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(uidIn(again)).isEqualTo(uidIn(first));
        // The same key on the other call is another movement, not a replay of the drop.
        String topUp = move("top-ups", "k1", "300", manager.getUid()).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.approvedByName").value("Shop Manager"))
                .andReturn().getResponse().getContentAsString();
        assertThat(uidIn(move("top-ups", "k1", "300", manager.getUid()).andReturn().getResponse()
                .getContentAsString())).isEqualTo(uidIn(topUp));
        drainOutbox();

        assertThat(net("1140")).isEqualByComparingTo("300");
        assertThat(net("1000")).as("two sales, less the drop, plus the top-up")
                .isEqualByComparingTo("2060");
        assertBalanced();
        assertThat(book(safeUid)).isEqualByComparingTo("300");
        assertThat(book(tillCashUid)).isEqualByComparingTo("2060");
        assertThat(jdbc.queryForList("SELECT txn_type || ' ' || direction FROM cash_transactions "
                + "WHERE source_ref IN (?, ?)", String.class, uidIn(first), uidIn(topUp)))
                .containsExactlyInAnyOrder("TRANSFER_OUT OUT", "TRANSFER_IN IN",
                        "TRANSFER_OUT OUT", "TRANSFER_IN IN");

        setCtx(manager);
        XReadDto x = sessionService.xRead(sessionUid);
        // 500 float + 300 added + 1,180 cash sale - 600 dropped
        assertThat(x.expectedCashAmount()).isEqualByComparingTo("1380");
        assertThat(x.safeDropTotal()).isEqualByComparingTo("600");
        assertThat(x.topUpTotal()).isEqualByComparingTo("300");
        assertThat(x.totalPayoutsNetAmount()).isEqualByComparingTo("600");
        assertThat(sessionService.listTopUps(sessionUid)).hasSize(1);
    }

    @Test
    void drop_needsAKey_aSafe_andAnOpenShift_topUp_needsAManager() throws Exception {
        move("safe-drops", null, "100", null).andExpect(status().isBadRequest());
        move("top-ups", "t1", "100", null).andExpect(status().isConflict());
        move("top-ups", "t1", "100", cashier.getUid()).andExpect(status().isForbidden());
        setCtx(cashier);
        assertThatThrownBy(() -> sessionService.recordPayout(sessionUid, new PosPayoutRequest(
                PosPayoutType.REFUND, BigDecimal.TEN, "Customer refund")))
                .isInstanceOf(ConflictException.class);

        String done = uidIn(move("safe-drops", "k2", "100", null).andReturn().getResponse()
                .getContentAsString());
        setCtx(root);
        tillService.updateTill(till.uid(), new UpdatePosTillRequest(null, null));
        move("safe-drops", "k3", "100", null).andExpect(status().isConflict());
        close("400", null);
        // A late retry of a finished drop still gets its answer; a new one is refused.
        assertThat(uidIn(move("safe-drops", "k2", "100", null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString())).isEqualTo(done);
        move("safe-drops", "k4", "100", null).andExpect(status().isConflict());
        assertThat(net("1140")).isEqualByComparingTo("100");
    }

    @Test
    void aSafeOnTheTillsOwnCashAccount_orABankAccount_isRefused() {
        setCtx(root);
        for (String wrong : List.of(tillCashUid, branchBankUid)) {
            assertThatThrownBy(() -> tillService.updateTill(till.uid(),
                    new UpdatePosTillRequest(null, wrong))).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(tillService.getTillByUid(till.uid()).safeAccountUid()).isEqualTo(safeUid);
    }

    @Test
    void counts_mustAgree_andTheCashierNeverSeesWhatTheSystemHad() throws Exception {
        sell(tender(TenderType.CASH, "1180"));
        sell(tender(TenderType.CARD, "1180"));
        assertThatThrownBy(() -> close("1600", List.of(count(TenderType.CASH, "1500"))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> close("1600", List.of(count(TenderType.CASH, "1600", "1000", 1))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> close("1600", List.of(count(TenderType.COMPLIMENTARY, "1"))))
                .isInstanceOf(IllegalArgumentException.class);

        close("1600", List.of(count(TenderType.CASH, "1600", "1000", 1, "200", 3, "50", 0),
                count(TenderType.CARD, "1000")));

        mockMvc.perform(get("/api/v1/pos/sessions/uid/" + sessionUid)
                        .header("Authorization", "Bearer " + token(cashier)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.safeAccountName").value("Shop safe"))
                .andExpect(jsonPath("$.data.countByDenomination").value(false))
                .andExpect(jsonPath("$.data.counts.length()").value(2))
                .andExpect(jsonPath("$.data.counts[0].systemAmount").value(nullValue()))
                .andExpect(jsonPath("$.data.counts[1].systemAmount").value(nullValue()))
                .andExpect(jsonPath("$.data.expectedCashAmount").value(nullValue()))
                .andExpect(jsonPath("$.data.varianceAmount").value(nullValue()))
                .andExpect(jsonPath("$.data.needsVarianceReason").value(nullValue()));
        setCtx(manager);
        PosSessionDto seen = sessionService.getSessionByUid(sessionUid);
        assertThat(seen.varianceAmount()).isEqualByComparingTo("-80");
        assertThat(seen.needsVarianceReason()).as("80 is within the usual 1,000").isFalse();
        assertThat(seen.counts()).filteredOn(c -> c.tenderType() == TenderType.CASH).singleElement()
                .satisfies(c -> {
                    assertThat(c.systemAmount()).isEqualByComparingTo("1680");
                    assertThat(c.denominations()).hasSize(2);
                });
        assertThat(seen.counts()).filteredOn(c -> c.tenderType() == TenderType.CARD).singleElement()
                .satisfies(c -> assertThat(c.systemAmount()).isEqualByComparingTo("1180"));
    }

    /** ADR-0092: the card sale is counted as cash. Only a person who may reconcile is told so. */
    @Test
    void countCheck_findsCardMoneyInTheCash_withoutTellingABlindCashier() throws Exception {
        sell(tender(TenderType.CASH, "1180"));
        sell(tender(TenderType.CARD, "1180"));
        // 500 float + 1,180 cash + 1,180 card
        var counts = List.of(count(TenderType.CASH, "2860"), count(TenderType.CARD, "1180"));
        setCtx(cashier);
        assertThat(check("2860", counts)).as("the cashier must not learn the count is wrong").isEmpty();
        assertThat(check("1680", counts("1680"))).as("nor that it is right, but the card was not counted")
                .containsExactly(SessionCountWarningDto.Code.OTHER_MONEY_NOT_COUNTED);
        setCtx(manager);
        assertThat(check("2860", counts))
                .containsExactly(SessionCountWarningDto.Code.OTHER_MONEY_IN_CASH);
        assertThat(check("1680", List.of(count(TenderType.CASH, "1680"), count(TenderType.CARD, "1180"))))
                .isEmpty();

        // Through the endpoint, as the cashier, and nothing was closed by asking.
        mockMvc.perform(post("/api/v1/pos/sessions/uid/" + sessionUid + "/count-check")
                        .header("Authorization", "Bearer " + token(cashier))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"countedCashAmount\":1180,\"counts\":["
                                + "{\"tenderType\":\"CASH\",\"amount\":1180},"
                                + "{\"tenderType\":\"CARD\",\"amount\":1180}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].code").value("SAME_AS_OTHER_COUNT"));
        close("2860", counts);
        setCtx(cashier);
        assertThat(sessionService.getSessionByUid(sessionUid).countWarnings()).isNull();
        setCtx(manager);
        assertThat(sessionService.getSessionByUid(sessionUid).countWarnings()).singleElement()
                .satisfies(w -> assertThat(w.amount()).isEqualByComparingTo("1180"));
        sessionService.reconcileSession(sessionUid, new ReconcileSessionRequest("Card slip in the count"));
        assertThat(sessionService.getSessionByUid(sessionUid).countWarnings()).isNull();
    }

    /** ADR-0092: the last count is offered as the next float, and recognised when it is left out. */
    @Test
    void theLastCount_isOfferedAsTheFloat_untilItIsBanked_andIsSpottedInTheNextCount() {
        setCtx(cashier);
        assertThat(sessionService.lastTillCount(till.uid())).as("the first shift").isNull();
        close("2000", null);
        setCtx(cashier);
        assertThat(sessionService.lastTillCount(till.uid()).countedCashAmount())
                .isEqualByComparingTo("2000");
        String first = sessionUid;
        sessionUid = sessionService.openSession(
                new OpenSessionRequest(till.uid(), BigDecimal.ZERO)).uid();
        assertThat(check("2000", null)).containsExactly(SessionCountWarningDto.Code.LAST_COUNT_IN_CASH);
        assertThat(check("1999", null)).isEmpty();
        sell(tender(TenderType.CASH, "1180"));
        assertThat(check("3180", null)).as("a blind cashier is not told").isEmpty();
        setCtx(manager);
        assertThat(check("3180", null)).containsExactly(SessionCountWarningDto.Code.LAST_COUNT_IN_CASH);

        setCtx(cashier);
        close("1180", null);
        setCtx(root);
        drainOutbox();
        deposits.record(deposit("SLIP-LAST", List.of(first, sessionUid)));
        setCtx(cashier);
        assertThat(sessionService.lastTillCount(till.uid())).as("taken to the bank").isNull();
    }

    @Test
    void anOpenShift_stillTellsTheTillItsFields_withDenominationsOn() throws Exception {
        rules(true, null, null);
        tillService.updateTill(till.uid(), new UpdatePosTillRequest(null, null));
        String json = mockMvc.perform(get("/api/v1/pos/sessions/uid/" + sessionUid)
                        .header("Authorization", "Bearer " + token(cashier)))
                .andExpect(jsonPath("$.data.countByDenomination").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(json).contains("\"safeAccountName\":null").contains("\"counts\":");
    }

    @Test
    void reconcile_needsAReasonAboveTheTolerance_andAnotherPerson() {
        sell(tender(TenderType.CASH, "1180"));
        close("100", null); // 1,580 short
        setCtx(manager);
        assertThatThrownBy(() -> sessionService.reconcileSession(sessionUid, new ReconcileSessionRequest(null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("reason");
        sessionService.reconcileSession(sessionUid, new ReconcileSessionRequest("Till was robbed"));
        PosSessionDto settled = sessionService.getSessionByUid(sessionUid);
        assertThat(settled.varianceReason()).as("an older till sends only notes")
                .isEqualTo("Till was robbed");
        assertThat(settled.reconciledByName()).isEqualTo("Shop Manager");
        drainOutbox();
        assertBalanced();

        // The manager's own shift: refused, root's too, until the company allows it.
        String own = openAndClose(manager);
        assertThatThrownBy(() -> sessionService.reconcileSession(own, new ReconcileSessionRequest(null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("your own shift");
        String roots = openAndClose(root);
        assertThatThrownBy(() -> sessionService.reconcileSession(roots, new ReconcileSessionRequest(null)))
                .isInstanceOf(ConflictException.class);
        rules(null, null, true);
        sessionService.reconcileSession(roots, new ReconcileSessionRequest(null));
        assertThat(sessionService.getSessionByUid(roots).status())
                .isEqualTo(PosSessionStatus.RECONCILED);
    }

    @Test
    void aSecondShift_onAnotherTill_isRefusedUntilTheFirstIsClosed() {
        setCtx(root);
        PosTillDto second = tillService.createTill(new CreatePosTillRequest(
                company.getUid(), branch.getId(), "Till 2", null));
        setCtx(cashier);
        assertThatThrownBy(() -> sessionService.openSession(
                new OpenSessionRequest(second.uid(), BigDecimal.ZERO)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("Till 1");
        close("500", null);
        assertThat(sessionService.openSession(new OpenSessionRequest(second.uid(), BigDecimal.ZERO))
                .status()).isEqualTo(PosSessionStatus.OPEN);
    }

    @Test
    void cashCount_waitsForTheShiftsOfItsTills() {
        close("500", null);
        setCtx(root);
        LocalDate today = calendar.today(company.getId());
        String count = cashCounts.open(new OpenCashCountRequest(
                company.getUid(), tillCashUid, today)).uid();
        cashCounts.recordDenominations(count, new RecordDenominationsRequest(
                List.of(new RecordDenominationsRequest.Line(new BigDecimal("100"), 1))));
        assertThatThrownBy(() -> cashCounts.reconcile(count)).isInstanceOf(ConflictException.class)
                .hasMessageContaining("1 closed shift");
        sessionService.reconcileSession(sessionUid, new ReconcileSessionRequest(null));
        assertThat(cashCounts.reconcile(count).status()).isEqualTo(CashCountStatus.RECONCILED);
    }

    @Test
    void deposit_movesTheMoney_withItsShifts_andASlipIsUsedOnce() throws Exception {
        sell(tender(TenderType.CASH, "1180"));
        move("safe-drops", "k1", "1000", null).andExpect(status().isOk());
        setCtx(accountant);
        assertThatThrownBy(() -> deposits.record(deposit("SLIP-1", List.of(sessionUid))))
                .as("the shift is still open").isInstanceOf(ConflictException.class);
        close("680", null);
        setCtx(accountant);
        assertThat(deposits.openSessions(company.getId(), branch.getId())).singleElement()
                .satisfies(s -> assertThat(s.safeDropTotal()).isEqualByComparingTo("1000"));

        String body = objectMapper.writeValueAsString(deposit("SLIP-1", List.of(sessionUid)));
        mockMvc.perform(post("/api/v1/cash/deposits").contentType(MediaType.APPLICATION_JSON)
                        .content(body).header("Authorization", "Bearer " + token(cashier)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/cash/deposits").contentType(MediaType.APPLICATION_JSON)
                        .content(body).header("Authorization", "Bearer " + token(accountant)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.depositNumber").value("BDP-0001"))
                .andExpect(jsonPath("$.data.sessions[0].uid").value(sessionUid));
        setCtx(accountant);
        assertThatThrownBy(() -> deposits.record(deposit(" slip-1 ", null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("slip");
        assertThatThrownBy(() -> deposits.record(deposit("SLIP-2", List.of(sessionUid))))
                .isInstanceOf(ConflictException.class).hasMessageContaining("BDP-0001");
        drainOutbox();

        assertThat(deposits.openSessions(company.getId(), null)).isEmpty();
        assertThat(net("1140")).as("dropped 1,000, banked 900").isEqualByComparingTo("100");
        assertThat(net("1130")).isEqualByComparingTo("900");
        assertThat(book(branchBankUid)).isEqualByComparingTo("900");
        assertThat(book(safeUid)).isEqualByComparingTo("100");
        assertBalanced();
        mockMvc.perform(get("/api/v1/cash/deposits").param("companyId", company.getId().toString())
                        .param("from", calendar.today(company.getId()).toString())
                        .header("Authorization", "Bearer " + token(accountant)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].sessionCount").value(1));
    }

    @Test
    void deposit_ofAnotherCompany_isOutOfReach() {
        setCtx(accountant);
        String uid = deposits.record(deposit("SLIP-9", null)).uid();
        Company other = companies.save(new Company(org, "TCAS2", "Other Shop"));
        Branch otherBranch = branches.save(new Branch(other, "TO1", "Other Branch"));
        AppUser stranger = users.save(newUser("tcash_stranger", "Other Accountant"));
        testData.seedMembership(stranger.getUid(), other.getUid());
        RequestContext.set(new RequestContext.Principal(stranger.getId(), stranger.getUsername(), false,
                other.getId(), otherBranch.getId(), null, org.getId()));

        assertThatThrownBy(() -> deposits.getByUid(uid)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> deposits.record(deposit("SLIP-10", null)))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> deposits.list(company.getId(), null, null, null, PageRequest.of(0, 10)))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> sessionService.listTopUps(sessionUid))
                .isInstanceOf(ForbiddenException.class);
    }

    // ---- helpers ---------------------------------------------------------------

    private ResultActions move(String path, String key, String amount, String approver) throws Exception {
        var request = post("/api/v1/pos/sessions/uid/" + sessionUid + "/" + path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new SafeCashRequest(new BigDecimal(amount), "note", approver)))
                .header("Authorization", "Bearer " + token(cashier));
        return mockMvc.perform(key == null ? request : request.header("Idempotency-Key", key));
    }

    private String uidIn(String json) throws Exception {
        return objectMapper.readTree(json).path("data").path("uid").asText();
    }

    private void close(String counted, List<CloseSessionRequest.Count> counts) {
        setCtx(cashier);
        sessionService.closeSession(sessionUid,
                new CloseSessionRequest(new BigDecimal(counted), null, counts));
    }

    private List<SessionCountWarningDto.Code> check(String counted, List<CloseSessionRequest.Count> counts) {
        return sessionService.checkCount(sessionUid,
                        new CloseSessionRequest(new BigDecimal(counted), null, counts)).stream()
                .map(SessionCountWarningDto::code).toList();
    }

    private static List<CloseSessionRequest.Count> counts(String cash) {
        return List.of(count(TenderType.CASH, cash));
    }

    private static CloseSessionRequest.Count count(TenderType type, String amount, Object... notes) {
        List<CloseSessionRequest.Denomination> denominations = new ArrayList<>();
        for (int i = 0; i < notes.length; i += 2) {
            denominations.add(new CloseSessionRequest.Denomination(
                    new BigDecimal((String) notes[i]), (Integer) notes[i + 1]));
        }
        return new CloseSessionRequest.Count(type, new BigDecimal(amount), denominations);
    }

    /** Opens and closes a balanced shift on Till 1; leaves {@code user} as the caller. */
    private String openAndClose(AppUser user) {
        setCtx(user);
        String uid = sessionService.openSession(new OpenSessionRequest(till.uid(), BigDecimal.ZERO)).uid();
        sessionService.closeSession(uid, new CloseSessionRequest(BigDecimal.ZERO, null));
        return uid;
    }

    private void rules(Boolean byDenomination, BigDecimal tolerance, Boolean allowSelf) {
        setCtx(root);
        salesSettings.update(new UpdateSalesSettingsRequest(company.getUid(), false, null, "TZS", true,
                null, null, null, null, null, null, null, null, null, byDenomination, tolerance, allowSelf));
    }

    private RecordBankDepositRequest deposit(String slip, List<String> sessions) {
        return new RecordBankDepositRequest(calendar.today(company.getId()), slip, safeUid, branchBankUid,
                new BigDecimal("900"), null, sessions);
    }

    private PosSaleRequest.LineItem line(int qty) {
        return new PosSaleRequest.LineItem(bread.id(), unitId(), BigDecimal.valueOf(qty), null, null);
    }

    private static PosSaleRequest.PosTender tender(TenderType type, String amount) {
        return new PosSaleRequest.PosTender(type, new BigDecimal(amount), "REF1", null, null, null, null);
    }

    private SalesInvoiceDto sell(PosSaleRequest.PosTender... tenders) {
        setCtx(cashier);
        return saleService.processTillSale(null, new PosSaleRequest(sessionUid, walkInId, null, "TZS",
                List.of(line(1)), List.of(tenders), null, null));
    }

    private String bankAccount(String glCode, String name) {
        String glUid = chartOfAccountService.create(new CreateAccountRequest(
                company.getUid(), glCode, name, AccountType.ASSET)).uid();
        return cashBankAccountService.create(new CreateCashBankAccountRequest(company.getUid(), null, name,
                CashBankAccountType.BANK, "Some Bank", glCode + "00", null, glUid, false)).uid();
    }

    private Long accountId(String uid) {
        return jdbc.queryForObject("SELECT id FROM cash_bank_accounts WHERE uid = ?", Long.class, uid);
    }

    private Long tillId(PosTillDto t) {
        return jdbc.queryForObject("SELECT id FROM pos_tills WHERE uid = ?", Long.class, t.uid());
    }

    private BigDecimal net(String glCode) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(l.debit_amount - l.credit_amount), 0) "
                + "FROM journal_lines l JOIN chart_of_accounts a ON a.id = l.account_id "
                + "WHERE l.company_id = ? AND a.account_code = ?", BigDecimal.class, company.getId(), glCode);
    }

    private BigDecimal book(String accountUid) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(CASE WHEN direction = 'IN' THEN amount ELSE -amount END), 0) "
                + "FROM cash_transactions WHERE cash_bank_account_id = ?", BigDecimal.class, accountId(accountUid));
    }

    private void assertBalanced() {
        assertThat(jdbc.queryForList("SELECT entry_id FROM journal_lines WHERE company_id = ? "
                + "GROUP BY entry_id HAVING SUM(debit_amount) <> SUM(credit_amount)", Long.class,
                company.getId())).isEmpty();
    }

    private String token(AppUser user) {
        return jwtService.issueAccessToken(user, company.getId(), branch.getId()).value();
    }

    /** Dispatches every pending outbox event (GL, stock, cash book), in order. */
    private void drainOutbox() {
        Set<Long> tried = new HashSet<>();
        for (int pass = 0; pass < 5; pass++) {
            List<Long> pending = domainEventRepo.findAll().stream()
                    .filter(e -> e.getStatus() == DomainEventStatus.PENDING && !tried.contains(e.getId()))
                    .sorted(Comparator.comparing(DomainEvent::getId)).map(DomainEvent::getId).toList();
            for (Long id : pending) {
                tried.add(id);
                dispatcher.dispatchOne(id);
            }
        }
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
