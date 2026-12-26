package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erp.modules.cashbank.domain.dto.CreateCashBankAccountRequest;
import com.erp.modules.cashbank.domain.enums.CashBankAccountType;
import com.erp.modules.cashbank.service.CashBankAccountService;
import com.erp.modules.cashbank.domain.dto.UpdateCashBankAccountRequest;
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
import com.erp.platform.security.jwt.JwtService;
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
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PosDebtPaymentDto;
import com.erp.modules.sales.domain.dto.PosDebtPaymentRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.CloseSessionRequest;
import com.erp.modules.sales.domain.dto.PosSaleReturnRequest;
import com.erp.modules.sales.domain.dto.PosTenderAccountDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.SetPosTenderAccountRequest;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
import com.erp.modules.sales.domain.enums.OfflineReviewStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.modules.stock.domain.dto.StockReceivedPayload;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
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
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ADR-0077 (#491): card, mobile money and cheque takings to their own accounts, end to end against a
 * real Postgres. The cashier is a plain user holding the shipped CASHIER role; the accountant holds
 * the shipped ACCOUNTANT role and is the one who may change the settings. 1,000 ex-VAT = 1,180 gross.
 */
@AutoConfigureMockMvc
class PosTenderAccountIT extends PostgresIntegrationTest {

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
    @Autowired private PosTenderAccountService settings;
    @Autowired private PosSaleReturnService returnService;
    @Autowired private PosTillService tillService;
    @Autowired private PosSessionService sessionService;
    @Autowired private PosSaleService saleService;
    @Autowired private PosCustomerAccountService accountService;
    @Autowired private PosOfflineSyncService offlineService;
    @Autowired private SalesInvoiceRepository invoiceRepo;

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
    private AppUser accountant;
    /** cash_bank_accounts uids, each on its own GL account. */
    private String mpesaUid;
    private String cardBankUid;
    private String branchBankUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        permissionResolver.invalidate();

        org = organisations.save(new Organisation("Till Credit IT Org"));
        company = companies.save(new Company(org, "TCRED", "Till Credit Co"));
        Branch b = new Branch(company, "TC1", "Till Credit Branch");
        b.setDefault(true);
        branch = branches.save(b);

        root = new AppUser("tacct_root", passwordEncoder.encode("R00t!Pass1"), "Credit Root");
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

        cashier = users.save(newUser("tacct_cashier", "Till Cashier"));
        assignBranch(cashier);
        grantRole(cashier, "CASHIER");
        manager = users.save(newUser("tacct_manager", "Shop Manager"));
        assignBranch(manager);
        grantRole(manager, "SALES_MANAGER");
        accountant = users.save(newUser("tacct_accountant", "Shop Accountant"));
        assignBranch(accountant);
        grantRole(accountant, "ACCOUNTANT");
        setCtx(root);
        mpesaUid = bankAccount("1110", "M-Pesa till");
        cardBankUid = bankAccount("1120", "Card bank");
        branchBankUid = bankAccount("1130", "Branch bank");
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
    // Which account
    // =========================================================================

    @Test
    void noSettings_everyTenderStillPostsToCash() {
        SalesInvoiceDto sale = sell(tender(TenderType.CARD, "1180"));
        drainOutbox();

        assertThat(net("1000")).as("exactly as before ADR-0077").isEqualByComparingTo("1180");
        assertThat(savedAccount(sale)).isNull();
    }

    @Test
    void tillBeatsBranch_branchBeatsCompany() {
        Long companyId = company.getId();
        Long branchId = branch.getId();
        Long tillId = tillId(till);
        assertThat(settings.accountFor(companyId, branchId, tillId, TenderType.CARD, null)).isEmpty();

        PosTenderAccountDto wide = map(TenderType.CARD, null, null, cardBankUid);
        assertThat(settings.accountFor(companyId, branchId, tillId, TenderType.CARD, null))
                .contains(accountId(cardBankUid));
        PosTenderAccountDto forBranch = map(TenderType.CARD, branch.getUid(), null, branchBankUid);
        assertThat(settings.accountFor(companyId, branchId, tillId, TenderType.CARD, null))
                .contains(accountId(branchBankUid));
        PosTenderAccountDto forTill = map(TenderType.CARD, null, till.uid(), mpesaUid);
        assertThat(forTill.branchUid()).as("a till brings its own branch").isEqualTo(branch.getUid());
        assertThat(settings.accountFor(companyId, branchId, tillId, TenderType.CARD, null))
                .contains(accountId(mpesaUid));
        assertThat(settings.accountFor(companyId, branchId, tillId + 1, TenderType.CARD, null))
                .as("another till of the branch").contains(accountId(branchBankUid));
        assertThat(settings.accountFor(companyId, branchId + 1, tillId + 1, TenderType.CARD, null))
                .as("another branch").contains(accountId(cardBankUid));
        assertThat(settings.accountFor(companyId, branchId, tillId, TenderType.MOBILE_MONEY, null))
                .as("another payment type").isEmpty();

        setCtx(accountant);
        settings.clear(forTill.uid());
        settings.clear(forBranch.uid());
        assertThat(settings.list(companyId)).singleElement()
                .satisfies(r -> assertThat(r.uid()).isEqualTo(wide.uid()));
        PosTenderAccountDto changed = map(TenderType.CARD, null, null, mpesaUid);
        assertThat(changed.uid()).as("same scope, same row").isEqualTo(wide.uid());
    }

    @Test
    void cashAndComplimentary_areNeverMapped() {
        setCtx(accountant);
        for (TenderType t : List.of(TenderType.CASH, TenderType.COMPLIMENTARY)) {
            assertThatThrownBy(() -> settings.set(request(t, null, null, mpesaUid)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Only card");
            assertThat(settings.accountFor(company.getId(), branch.getId(), tillId(till), t, null)).isEmpty();
            assertThat(settings.accountFor(company.getId(), branch.getId(), tillId(till), t,
                    accountId(mpesaUid))).as("not even when the client names an account").isEmpty();
        }
        String drawerUid = jdbc.queryForObject("SELECT uid FROM cash_bank_accounts WHERE company_id = ? "
                + "AND name = 'Till Cash'", String.class, company.getId());
        assertThatThrownBy(() -> settings.set(request(TenderType.CARD, null, null, drawerUid)))
                .hasMessageContaining("cash sales already go to");
    }

    @Test
    void aSwitchedOffLedgerAccount_isRefused_andFlaggedIfItHappensLater() {
        map(TenderType.CARD, null, null, cardBankUid);
        setCtx(root);
        for (String code : List.of("1110", "1120")) {
            chartOfAccountService.deactivate(chartOfAccountRepo
                    .findByCompanyIdAndAccountCode(company.getId(), code).orElseThrow().getUid());
        }
        setCtx(accountant);
        assertThatThrownBy(() -> settings.set(request(TenderType.MOBILE_MONEY, null, null, mpesaUid)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("switched off");
        assertThat(settings.list(company.getId())).singleElement()
                .satisfies(r -> assertThat(r.bookedAsCash()).isTrue());
    }

    @Test
    void accountNamedByTheTill_isUsedOnlyIfItIsAnActiveAccountOfThisCompany() {
        map(TenderType.CARD, null, null, cardBankUid);
        Long companyId = company.getId();
        assertThat(settings.accountFor(companyId, branch.getId(), tillId(till), TenderType.CARD,
                accountId(mpesaUid))).contains(accountId(mpesaUid));
        assertThat(settings.accountFor(companyId, branch.getId(), tillId(till), TenderType.CARD, 999_999L))
                .as("unknown or foreign: the setting is used instead").contains(accountId(cardBankUid));
        setCtx(root);
        cashBankAccountService.update(mpesaUid, active(false));
        assertThat(settings.accountFor(companyId, branch.getId(), tillId(till), TenderType.CARD,
                accountId(mpesaUid))).contains(accountId(cardBankUid));
    }

    // =========================================================================
    // Sales, voids and returns
    // =========================================================================

    @Test
    void cardMobileMoneyAndCheque_landInTheirOwnAccounts_andTheDrawerExpectsOnlyCash() {
        map(TenderType.CARD, null, null, cardBankUid);
        map(TenderType.MOBILE_MONEY, null, null, mpesaUid);
        map(TenderType.CHEQUE, null, null, branchBankUid);

        sell(tender(TenderType.CARD, "1180"));
        sell(tender(TenderType.CASH, "500"), tender(TenderType.MOBILE_MONEY, "680"));
        sell(tender(TenderType.CHEQUE, "1180"));
        drainOutbox();

        assertThat(net("1120")).isEqualByComparingTo("1180");
        assertThat(net("1110")).isEqualByComparingTo("680");
        assertThat(net("1130")).isEqualByComparingTo("1180");
        assertThat(net("1000")).as("only the cash").isEqualByComparingTo("500");
        assertThat(book(cardBankUid)).as("cash book agrees").isEqualByComparingTo("1180");
        assertThat(book(mpesaUid)).isEqualByComparingTo("680");
        assertThat(book(branchBankUid)).isEqualByComparingTo("1180");
        assertBalanced();
        setCtx(root);
        assertThat(sessionService.xRead(sessionUid).expectedCashAmount()).isEqualByComparingTo("500");
    }

    @Test
    void settingChangedMidShift_appliesToLaterSalesOnly_evenIfTheEarlierOneIsNotPostedYet() {
        SalesInvoiceDto before = sell(tender(TenderType.CARD, "1180"));
        map(TenderType.CARD, null, null, cardBankUid);
        SalesInvoiceDto first = sell(tender(TenderType.CARD, "1180"));
        map(TenderType.CARD, null, null, branchBankUid);
        drainOutbox();

        assertThat(savedAccount(before)).isNull();
        assertThat(savedAccount(first)).isEqualTo(accountId(cardBankUid));
        assertThat(net("1000")).isEqualByComparingTo("1180");
        assertThat(net("1120")).as("the account it was sold with").isEqualByComparingTo("1180");
        assertThat(net("1130")).isEqualByComparingTo("0");
    }

    @Test
    void voidedSale_takesTheMoneyBackOutOfTheSameAccount_evenAfterTheSettingChanged() {
        map(TenderType.CARD, null, null, cardBankUid);
        SalesInvoiceDto sale = sell(tender(TenderType.CARD, "1180"));
        drainOutbox();
        map(TenderType.CARD, null, null, branchBankUid);

        setCtx(cashier);
        saleService.reverseSale(sale.uid(), new VoidInvoiceRequest("Wrong item", manager.getUid()));
        drainOutbox();

        assertThat(net("1120")).isEqualByComparingTo("0");
        assertThat(net("1130")).isEqualByComparingTo("0");
        assertThat(net("1000")).isEqualByComparingTo("0");
        assertThat(book(cardBankUid)).isEqualByComparingTo("0");
        assertBalanced();
    }

    @Test
    void itemReturnOnACardSale_isRefundedFromTheDrawer_soCashIsCredited() {
        map(TenderType.CARD, null, null, cardBankUid);
        SalesInvoiceDto sale = sell(tender(TenderType.CARD, "1180"));
        drainOutbox();

        String lineUid = jdbc.queryForObject("SELECT l.uid FROM sales_invoice_lines l "
                + "JOIN sales_invoices i ON i.id = l.invoice_id WHERE i.uid = ?", String.class, sale.uid());
        setCtx(cashier);
        returnService.returnItems(sale.uid(), "ret-1", new PosSaleReturnRequest("Stale bread",
                manager.getUid(), List.of(new PosSaleReturnRequest.LineDto(lineUid, BigDecimal.ONE))));
        drainOutbox();

        assertThat(net("1120")).as("the card money stays in the bank").isEqualByComparingTo("1180");
        assertThat(net("1000")).as("the refund left the drawer").isEqualByComparingTo("-1180");
        assertBalanced();
    }

    // =========================================================================
    // Offline sales and debt payments
    // =========================================================================

    @Test
    void offlineSale_andAHeldSalePostedLater_useTheSetting() {
        map(TenderType.MOBILE_MONEY, null, till.uid(), mpesaUid);
        setCtx(cashier);
        var synced = offlineService.sync(offline("OFF-T1-000201")).sales().get(0);
        assertThat(synced.status()).isEqualTo("POSTED");
        drainOutbox();
        assertThat(net("1110")).isEqualByComparingTo("1180");

        setCtx(cashier);
        var late = offline("OFF-T1-000202");
        sessionService.closeSession(sessionUid, new CloseSessionRequest(BigDecimal.ZERO, null));
        assertThat(offlineService.sync(late).sales().get(0).status()).isEqualTo("HELD");
        setCtx(root);
        offlineService.postHeldSale(offlineService.listReviews(OfflineReviewStatus.OPEN, 0, 20)
                .getContent().get(0).uid());
        drainOutbox();
        assertThat(net("1110")).isEqualByComparingTo("2360");
        assertThat(net("1000")).isEqualByComparingTo("0");
    }

    @Test
    void debtPayment_followsTheSetting_andIsNeverBlockedByAnInactiveAccount() {
        setCtx(cashier);
        SalesInvoiceDto credit = saleService.processTillSale(null, new PosSaleRequest(sessionUid,
                creditCustomerId, null, "TZS", List.of(line(2)), List.of(), null, null, null, null, null,
                true, null));
        dispatchSale(credit.uid());
        map(TenderType.MOBILE_MONEY, null, null, mpesaUid);

        payDebt("500", TenderType.MOBILE_MONEY, "MP1");
        payDebt("300", TenderType.CASH, null);
        drainOutbox();
        assertThat(net("1110")).isEqualByComparingTo("500");
        assertThat(net("1000")).isEqualByComparingTo("300");

        // Closed behind the guard's back (an old row, a restore): the customer can still pay.
        jdbc.update("UPDATE cash_bank_accounts SET active = false WHERE uid = ?", mpesaUid);
        payDebt("200", TenderType.MOBILE_MONEY, "MP2");
        drainOutbox();
        assertThat(net("1110")).isEqualByComparingTo("500");
        assertThat(net("1000")).as("the company default").isEqualByComparingTo("500");
    }

    // =========================================================================
    // Guards: deactivation, permissions, other companies
    // =========================================================================

    @Test
    void accountInUseByTheTills_cannotBeDeactivated_untilTheSettingIsRemoved() {
        PosTenderAccountDto row = map(TenderType.CARD, null, null, cardBankUid);
        setCtx(accountant);
        assertThatThrownBy(() -> cashBankAccountService.update(cardBankUid, active(false)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("The tills send");
        settings.clear(row.uid());
        assertThat(cashBankAccountService.update(cardBankUid, active(false)).active()).isFalse();
        assertThatThrownBy(() -> settings.set(request(TenderType.CARD, null, null, cardBankUid)))
                .hasMessageContaining("inactive");
    }

    @Test
    void anotherCompany_canNeitherBeReadNorMapped() {
        setCtx(root);
        Organisation otherOrg = organisations.save(new Organisation("Other Org"));
        Company other = companies.save(new Company(otherOrg, "OTHR", "Other Co"));
        Branch otherBranch = branches.save(new Branch(other, "OT1", "Other Branch"));
        PosTenderAccountDto mine = map(TenderType.CARD, null, null, cardBankUid);

        AppUser stranger = new AppUser("tacct_stranger", passwordEncoder.encode("Us3r!Pass1"), "Stranger");
        stranger.setOrganisationId(otherOrg.getId());
        stranger = users.save(stranger);
        RequestContext.set(new RequestContext.Principal(stranger.getId(), stranger.getUsername(), false,
                other.getId(), otherBranch.getId(), null, otherOrg.getId()));
        assertThatThrownBy(() -> settings.list(company.getId())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> settings.clear(mine.uid())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> settings.set(request(TenderType.CARD, null, null, mpesaUid)))
                .isInstanceOf(RuntimeException.class);
        // Own company, someone else's account.
        assertThatThrownBy(() -> settings.set(new SetPosTenderAccountRequest(other.getUid(), null, null,
                TenderType.CARD, mpesaUid))).isInstanceOf(NotFoundException.class);
        assertThat(settings.accountFor(other.getId(), otherBranch.getId(), null, TenderType.CARD,
                accountId(mpesaUid))).as("a till cannot name it either").isEmpty();

        setCtx(accountant);
        assertThatThrownBy(() -> settings.set(request(TenderType.CARD, otherBranch.getUid(), null, mpesaUid)))
                .isInstanceOf(NotFoundException.class);
        assertThat(settings.list(company.getId())).hasSize(1);
    }

    @Test
    void http_accountantMaySetAndRemove_cashierMayNot() throws Exception {
        String accountantToken = token(accountant);
        String cashierToken = token(cashier);
        String body = objectMapper.writeValueAsString(Map.of("companyUid", company.getUid(),
                "tenderType", "CARD", "cashBankAccountUid", cardBankUid));
        String base = "/api/v1/pos/tender-accounts";

        mockMvc.perform(put(base).header("Authorization", "Bearer " + cashierToken)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mockMvc.perform(put(base).header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accountName").value("Card bank"));
        mockMvc.perform(get(base).param("companyId", String.valueOf(company.getId()))
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1));
        mockMvc.perform(get("/api/v1/cash/accounts/options").param("companyId",
                        String.valueOf(company.getId())).header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk());

        setCtx(accountant);
        String uid = settings.list(company.getId()).get(0).uid();
        mockMvc.perform(delete(base + "/uid/" + uid).header("Authorization", "Bearer " + cashierToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete(base + "/uid/" + uid).header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isNoContent());
        setCtx(accountant);
        assertThat(settings.list(company.getId())).isEmpty();
    }

    // ------------------------------------------------------------------------- helpers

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

    private OfflineSyncRequest offline(String number) {
        return new OfflineSyncRequest(till.uid(), List.of(), List.of(new OfflineSyncRequest.OfflineSale(
                UUID.randomUUID().toString(), number, Instant.now().minusSeconds(60), sessionUid, null,
                walkInId, "TZS", List.of(new OfflineSyncRequest.Line(bread.id(), unitId(), BigDecimal.ONE,
                        new BigDecimal("1000"), false)),
                List.of(new OfflineSyncRequest.Tender(TenderType.MOBILE_MONEY, UNIT_GROSS, "MP-" + number)),
                UNIT_GROSS, null, null)), List.of());
    }

    private void payDebt(String amount, TenderType type, String reference) {
        setCtx(cashier);
        PosDebtPaymentDto paid = accountService.takeDebtPayment(sessionUid, null,
                new PosDebtPaymentRequest(creditCustomerUid, new BigDecimal(amount), type, reference));
        assertThat(paid.receiptNumber()).isNotBlank();
    }

    private String bankAccount(String glCode, String name) {
        String glUid = chartOfAccountService.create(new CreateAccountRequest(
                company.getUid(), glCode, name, AccountType.ASSET)).uid();
        return cashBankAccountService.create(new CreateCashBankAccountRequest(company.getUid(), null, name,
                CashBankAccountType.BANK, "Some Bank", glCode + "00", null, glUid, false)).uid();
    }

    private static UpdateCashBankAccountRequest active(boolean active) {
        return new UpdateCashBankAccountRequest(null, null, null, null, active);
    }

    private SetPosTenderAccountRequest request(TenderType type, String branchUid, String tillUid,
                                               String accountUid) {
        return new SetPosTenderAccountRequest(company.getUid(), branchUid, tillUid, type, accountUid);
    }

    /** Set as the accountant, who holds CASH.ACCOUNT.MANAGE; leaves the accountant signed in. */
    private PosTenderAccountDto map(TenderType type, String branchUid, String tillUid, String accountUid) {
        setCtx(accountant);
        return settings.set(request(type, branchUid, tillUid, accountUid));
    }

    private Long accountId(String uid) {
        return jdbc.queryForObject("SELECT id FROM cash_bank_accounts WHERE uid = ?", Long.class, uid);
    }

    private Long tillId(PosTillDto t) {
        return jdbc.queryForObject("SELECT id FROM pos_tills WHERE uid = ?", Long.class, t.uid());
    }

    private Long savedAccount(SalesInvoiceDto sale) {
        return jdbc.queryForObject("SELECT p.cash_bank_account_id FROM sales_invoice_payments p "
                + "JOIN sales_invoices i ON i.id = p.invoice_id WHERE i.uid = ?", Long.class, sale.uid());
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
