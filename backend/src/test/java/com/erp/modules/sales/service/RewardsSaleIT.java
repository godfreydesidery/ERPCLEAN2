package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.sales.domain.exception.PosSaleFlowException;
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
import com.erp.modules.products.service.PricingRuleService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.products.service.UnitOfMeasureService;
import com.erp.modules.sales.domain.dto.AddInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.CreateSalesInvoiceRequest;
import com.erp.modules.sales.domain.dto.FinaliseInvoiceRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosSaleReturnRequest;
import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceLineDto;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.domain.dto.AdjustPointsRequest;
import com.erp.modules.sales.domain.dto.PosSaleReturnDto;
import com.erp.modules.sales.domain.dto.RewardsSettingsDto;
import com.erp.modules.sales.domain.dto.SellVoucherRequest;
import com.erp.modules.sales.domain.dto.SoldVoucherDto;
import com.erp.modules.sales.domain.dto.VoucherRowDto;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.domain.PageRequest;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/** ADR-0086: customer points and gift vouchers on the real sale path, books included. */
class RewardsSaleIT extends PostgresIntegrationTest {

    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private UserBranchRepository userBranches;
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
    @Autowired private PricingRuleService pricingRules;
    @Autowired private AgentService agentService;
    @Autowired private CustomerService customerService;
    @Autowired private PosTillService tillService;
    @Autowired private PosSessionService sessionService;
    @Autowired private PosSaleService saleService;
    @Autowired private PosQuoteService quoteService;
    @Autowired private PosSaleReturnService returnService;
    @Autowired private SalesInvoiceService invoiceService;
    @Autowired private SalesSettingsService salesSettingsService;
    @Autowired private DomainEventRepository domainEventRepo;
    @Autowired private DomainEventDispatcher dispatcher;
    @Autowired private OutboxPublisher outboxPublisher;
    @Autowired private TransactionTemplate txTemplate;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private RewardsService rewardsService;
    @Autowired private GiftVoucherService voucherService;

    private Company company;
    private Branch branch;
    private Long rootId;
    private Long cashierId;
    private Long customerId;
    private String customerUid;
    private Long walkInId;
    private Long unitId;
    private String unitUid;
    private String priceListUid;
    private String sessionUid;
    private String tillUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        Organisation org = organisations.save(new Organisation("Reward Org"));
        company = companies.save(new Company(org, "REWARDS", "Offer Sale Co"));
        branch = branches.save(new Branch(company, "OF1", "Offer Branch"));
        AppUser root = new AppUser("reward_root", passwordEncoder.encode("R00t!Pass1"), "Offer Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        rootId = users.save(root).getId();
        asRoot();

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        taxRateSeeder.seedDefaults(company.getId());
        String cashGlUid = chartOfAccountRepo
                .findByCompanyIdAndAccountCode(company.getId(), "1000")
                .or(() -> chartOfAccountRepo.findByCompanyIdAndAccountCode(company.getId(), "1100"))
                .orElseThrow().getUid();
        cashBankAccountService.create(new CreateCashBankAccountRequest(company.getUid(), null,
                "POS Cash", CashBankAccountType.CASH, null, null, null, cashGlUid, true));
        var unit = unitService.create(
                new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces"));
        unitId = unit.id();
        unitUid = unit.uid();
        priceListUid = priceListService.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();

        AppUser cashier = new AppUser("reward_cashier", passwordEncoder.encode("C@sh1Pass"), "Cashier");
        cashier.setOrganisationId(org.getId());
        cashierId = users.save(cashier).getId();
        userBranches.save(new UserBranch(cashierId, branch, rootId));
        agentService.create(new CreateAgentRequest(company.getId(), PartyType.INDIVIDUAL,
                "Cashier Agent", null, null, null, null, null, null, null, null, null, null, null,
                null, AgentKind.INTERNAL, cashierId));
        var customer = customerService.create(new CreateCustomerRequest(company.getId(),
                PartyType.INDIVIDUAL, "Walk-In Customer", null, null, null, null, null, null, null,
                null, null, null, null, null, CustomerKind.CASH_WALK_IN, null, null, null));
        walkInId = customer.id();
        var named = customerService.create(new CreateCustomerRequest(company.getId(),
                PartyType.INDIVIDUAL, "Named Customer", null, null, null, null, null, null, null,
                null, null, null, null, null, CustomerKind.CASH_WALK_IN, null, null, null));
        customerId = named.id();
        customerUid = named.uid();
        PosTillDto till = tillService.createTill(new CreatePosTillRequest(
                company.getUid(), branch.getId(), "Till 1", null));
        tillUid = till.uid();
        asCashier();
        sessionUid = sessionService.openSession(
                new OpenSessionRequest(tillUid, BigDecimal.ZERO)).uid();
        asRoot();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void offByDefault_noPointsAreGiven_andNoVoucherCanBeSoldOrUsed() {
        ProductDto soap = stocked("Soap", "10000", "500");
        asCashier();

        SalesInvoiceDto sold = saleService.processSale(null, sale(customerId, soap, "1"));

        assertThat(sold.pointsEarned()).isNull();
        assertThat(sold.pointsBalance()).isNull();
        assertThat(points()).isZero();
        assertThat(count("customer_point_entries")).isZero();
        refused(() -> voucherService.sell("k", sellCash("5000")), "VOUCHERS_NOT_ENABLED");
        refused(() -> saleService.processSale(null, sale(customerId, soap, "1",
                voucher("AAAA-BBBB-CCCC", "1000"), cash("10800"))), "VOUCHERS_NOT_ENABLED");
        refused(() -> saleService.processSale(null, sale(customerId, soap, "1",
                pointsTender("1000"), cash("10800"))), "POINTS_NOT_ENABLED");
        assertThat(count("sales_invoices")).isEqualTo(1);
    }

    @Test
    void pointsAreEarnedOnMoneyPaid_andSpentAsPayment() {
        switchOn(false);
        ProductDto soap = stocked("Soap", "10000", "500");
        rewardsService.adjust(customerUid, new AdjustPointsRequest(500, "opening points"));
        asCashier();

        SalesInvoiceDto sold = saleService.processSale(null, sale(customerId, soap, "1",
                pointsTender("600"), pointsTender("400"), cash("10800")));

        assertThat(sold.pointsEarned()).isEqualTo(10);
        assertThat(sold.pointsBalance()).isEqualTo(410);
        refused(() -> saleService.processSale(null, sale(customerId, soap, "1",
                pointsTender("5000"), cash("6800"))), "NOT_ENOUGH_POINTS");
        refused(() -> saleService.processSale(null, sale(customerId, soap, "1",
                pointsTender("1005"), cash("10795"))), "NOT_ENOUGH_POINTS");
        asRoot();
        rewardsService.saveSettings(company.getUid(), new RewardsSettingsDto(company.getUid(), null,
                null, null, 100, null, null, null, null));
        asCashier();
        refused(() -> saleService.processSale(null, sale(customerId, soap, "1",
                pointsTender("990"), cash("10810"))), "NOT_ENOUGH_POINTS"); // 99 points, 100 needed
        refused(() -> saleService.processSale(null, sale(walkInId, soap, "1",
                pointsTender("1000"), cash("10800"))), "POINTS_CUSTOMER_REQUIRED");
        assertThat(points()).isEqualTo(410);
        booksAgree();
    }

    @ExtendWith(OutputCaptureExtension.class)
    @Test
    void aVoucherIsMoneyOwed_usedInParts_andItsCodeIsNeverKept(CapturedOutput output) {
        switchOn(false);
        ProductDto soap = stocked("Soap", "10000", "500");
        asCashier();

        SoldVoucherDto gift = voucherService.sell("gift-1", sellCash("20000"));
        SalesInvoiceDto sold = saleService.processSale(null,
                sale(walkInId, soap, "1", voucher(gift.code(), "11800")));

        assertThat(voucherService.check(gift.code().toLowerCase().replace("-", " ")).balance())
                .isEqualByComparingTo("8200");
        assertThat(sold.pointsEarned()).isNull();
        refused(() -> saleService.processSale(null, sale(walkInId, soap, "1",
                voucher(gift.code(), "11800"))), "VOUCHER_BALANCE_TOO_LOW");
        refused(() -> voucherService.check("ZZZZ-ZZZZ-ZZZZ"), "VOUCHER_NOT_FOUND");
        var blind = sessionService.xRead(sessionUid);
        assertThat(blind.expectedCashAmount()).as("a cashier counts blind (#563 P7)").isNull();
        assertThat(blind.totalSalesAmount()).isNull();
        assertThat(blind.vouchers().sold()).isEmpty();
        asRoot();
        var read = sessionService.xRead(sessionUid);
        asCashier();
        assertThat(read.expectedCashAmount()).isEqualByComparingTo("20000");
        assertThat(read.totalSalesAmount()).isEqualByComparingTo("11800");
        assertThat(read.vouchers().sold()).singleElement().satisfies(s -> {
            assertThat(s.tenderType()).isEqualTo(TenderType.CASH);
            assertThat(s.amount()).isEqualByComparingTo("20000");
        });
        assertThat(read.vouchers().used()).isEqualByComparingTo("11800");
        booksAgree();
        String bare = gift.code().replace("-", "");
        for (String table : List.of("gift_vouchers", "gift_voucher_entries", "audit_logs",
                "domain_events", "sales_invoice_payments", "pos_sale_idempotency",
                "journal_entries", "journal_lines")) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " t WHERE t::text "
                    + "ILIKE ? OR t::text ILIKE ?", Integer.class,
                    "%" + bare + "%", "%" + gift.code() + "%")).as(table).isZero();
        }
        assertThat(output.getAll()).doesNotContain(bare).doesNotContain(gift.code());
        assertThat(gift.toString()).doesNotContain(gift.code());
        assertThat(voucher(gift.code(), "1").toString()).doesNotContain(gift.code());
    }

    @Test
    void theSameSellRequestTwice_makesOneVoucher_withANewCode() {
        switchOn(false);
        asCashier();

        SoldVoucherDto first = voucherService.sell("gift-1", sellCash("5000"));
        SoldVoucherDto again = voucherService.sell("gift-1", sellCash("5000"));

        assertThat(again.uid()).isEqualTo(first.uid());
        assertThat(again.code()).isNotEqualTo(first.code());
        assertThat(count("gift_vouchers")).isEqualTo(1);
        assertThat(count("gift_voucher_entries")).isEqualTo(1);
        refused(() -> voucherService.check(first.code()), "VOUCHER_NOT_FOUND");
        assertThat(voucherService.check(again.code()).balance()).isEqualByComparingTo("5000");
        booksAgree();
    }

    @Test
    void twoTillsSpendingTheSameVoucher_onlyOneSucceeds() throws Exception {
        switchOn(false);
        ProductDto soap = stocked("Soap", "10000", "500");
        asCashier();
        SoldVoucherDto gift = voucherService.sell("gift-1", sellCash("11800"));
        PosSaleRequest request = sale(walkInId, soap, "1", voucher(gift.code(), "11800"));

        assertThat(twice(() -> saleService.processSale(null, request),
                "VOUCHER_BALANCE_TOO_LOW")).containsExactlyInAnyOrder(true, false);

        assertThat(count("sales_invoices")).isEqualTo(1);
        booksAgree();
    }

    @Test
    void twoTillsSpendingTheSamePoints_onlyOneSucceeds() throws Exception {
        switchOn(false);
        ProductDto soap = stocked("Soap", "10000", "500");
        rewardsService.adjust(customerUid, new AdjustPointsRequest(500, "opening points"));
        PosSaleRequest request = sale(customerId, soap, "1", pointsTender("5000"), cash("6800"));

        assertThat(twice(() -> saleService.processSale(null, request), "NOT_ENOUGH_POINTS"))
                .containsExactlyInAnyOrder(true, false);

        assertThat(points()).isEqualTo(6);
        booksAgree();
    }

    @Test
    void returningASalePaidThreeWays_putsEachBackWhereItCameFrom() {
        switchOn(false);
        ProductDto soap = stocked("Soap", "10000", "500");
        rewardsService.adjust(customerUid, new AdjustPointsRequest(500, "opening points"));
        asCashier();
        SoldVoucherDto gift = voucherService.sell("gift-1", sellCash("10000"));
        SalesInvoiceDto sold = saleService.processSale(null, sale(customerId, soap, "3",
                voucher(gift.code(), "10000"), pointsTender("5000"), cash("20400")));
        assertThat(points()).isEqualTo(20);   // 500 - 500 + floor(20400 / 1000)
        String lineUid = invoiceService.listLines(sold.uid()).get(0).uid();
        asRoot();

        PosSaleReturnDto first = giveBack(sold, lineUid, "1", false, "back-1");

        assertThat(first.grossAmount()).isEqualByComparingTo("11800");
        assertThat(first.voucherRefundAmount()).isEqualByComparingTo("10000");
        assertThat(first.pointsRefundAmount()).isEqualByComparingTo("1800");
        assertThat(first.cashRefundAmount()).isEqualByComparingTo("0");
        assertThat(first.pointsTakenBack()).isEqualTo(7);

        PosSaleReturnDto rest = giveBack(sold, lineUid, "2", false, "back-2");

        assertThat(rest.voucherRefundAmount()).isEqualByComparingTo("0");
        assertThat(rest.pointsRefundAmount()).isEqualByComparingTo("3200");
        assertThat(rest.cashRefundAmount()).isEqualByComparingTo("20400");
        assertThat(rest.pointsTakenBack()).isEqualTo(13);
        assertThat(points()).isEqualTo(500);
        assertThat(voucherService.check(gift.code()).balance()).isEqualByComparingTo("10000");
        booksAgree();
        assertThat(sessionService.xRead(sessionUid).totalPayoutsNetAmount())
                .isEqualByComparingTo("20400");
    }

    @Test
    void reversingASalePaidThreeWays_givesEverythingBack() {
        switchOn(false);
        ProductDto soap = stocked("Soap", "10000", "500");
        rewardsService.adjust(customerUid, new AdjustPointsRequest(500, "opening points"));
        asCashier();
        SoldVoucherDto gift = voucherService.sell("gift-1", sellCash("10000"));
        SalesInvoiceDto sold = saleService.processSale(null, sale(customerId, soap, "3",
                voucher(gift.code(), "10000"), pointsTender("5000"), cash("20400")));
        booksAgree();
        asRoot();

        saleService.reverseSale(sold.uid(), "wrong items");

        assertThat(points()).isEqualTo(500);
        assertThat(voucherService.check(gift.code()).balance()).isEqualByComparingTo("10000");
        booksAgree();
    }

    @Test
    void reversingASaleWhosePointsWereSpent_leavesTheCustomerOwingPoints() {
        switchOn(false);
        ProductDto soap = stocked("Soap", "10000", "500");
        asCashier();
        SalesInvoiceDto earned = saleService.processSale(null, sale(customerId, soap, "3"));
        assertThat(points()).isEqualTo(35);
        saleService.processSale(null, sale(customerId, soap, "1",
                pointsTender("350"), cash("11450")));
        asRoot();

        saleService.reverseSale(earned.uid(), "wrong items");

        assertThat(points()).isEqualTo(11 - 35 + 35 - 35);
        booksAgree();
    }

    @Test
    void aRefundAsAVoucher_needsTheSetting_andARetryGivesANewCode() {
        switchOn(false);
        ProductDto soap = stocked("Soap", "10000", "500");
        asCashier();
        SalesInvoiceDto sold = saleService.processSale(null, sale(walkInId, soap, "1"));
        String lineUid = invoiceService.listLines(sold.uid()).get(0).uid();
        asRoot();
        assertThatThrownBy(() -> giveBack(sold, lineUid, "1", true, "back-1"))
                .isInstanceOfSatisfying(PosSaleFlowException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo("VOUCHERS_NOT_ENABLED"));
        switchOn(true);

        PosSaleReturnDto back = giveBack(sold, lineUid, "1", true, "back-2");
        PosSaleReturnDto again = giveBack(sold, lineUid, "1", true, "back-2");

        assertThat(back.cashRefundAmount()).isEqualByComparingTo("0");
        assertThat(back.voucherRefundAmount()).isEqualByComparingTo("11800");
        assertThat(back.voucherExpiresOn()).isNotNull();
        assertThat(back.toString()).doesNotContain(back.voucherCode());
        assertThat(again.uid()).isEqualTo(back.uid());
        assertThat(again.voucherCode()).isNotNull().isNotEqualTo(back.voucherCode());
        assertThat(count("gift_vouchers")).isEqualTo(1);
        refused(() -> voucherService.check(back.voucherCode()), "VOUCHER_NOT_FOUND");
        assertThat(voucherService.check(again.voucherCode()).balance())
                .isEqualByComparingTo("11800");
        booksAgree();
    }

    @Test
    void cancellingAnUnusedVoucherInItsShift_handsTheMoneyBack_butNotAUsedOne() {
        switchOn(false);
        ProductDto soap = stocked("Soap", "1000", "500");
        asCashier();
        SoldVoucherDto unused = voucherService.sell("gift-1", sellCash("5000"));
        SoldVoucherDto used = voucherService.sell("gift-2", sellCash("5000"));
        saleService.processSale(null, sale(walkInId, soap, "1", voucher(used.code(), "1180")));
        SoldVoucherDto spent = voucherService.sell("gift-3", sellCash("1180"));
        saleService.processSale(null, sale(walkInId, soap, "1", voucher(spent.code(), "1180")));
        asRoot();
        assertThat(voucherService.list(company.getId(), "USED", null, PageRequest.of(0, 10)))
                .singleElement().satisfies(v -> assertThat(v.uid()).isEqualTo(spent.uid()));
        assertThat(voucherService.list(company.getId(), "ACTIVE", null, PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(2);

        VoucherRowDto first = voucherService.cancel(unused.uid(), "sold by mistake");
        VoucherRowDto second = voucherService.cancel(used.uid(), "reported lost");

        assertThat(first.cashRefundAmount()).isEqualByComparingTo("5000");
        assertThat(second.cashRefundAmount()).isEqualByComparingTo("0");
        assertThat(second.status()).isEqualTo("CANCELLED");
        refused(() -> saleService.processSale(null,
                sale(walkInId, soap, "1", voucher(used.code(), "1180"))), "VOUCHER_CANCELLED");
        assertThat(sessionService.xRead(sessionUid).vouchers().cancelledCash())
                .isEqualByComparingTo("5000");
        assertThat(voucherService.list(company.getId(), "CANCELLED", null, PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(2);
        booksAgree();
    }

    @Test
    void vouchersAndIdlePointsRunOut() {
        switchOn(false);
        ProductDto soap = stocked("Soap", "10000", "500");
        asCashier();
        SalesInvoiceDto sold = saleService.processSale(null, sale(customerId, soap, "1"));
        SoldVoucherDto gift = voucherService.sell("gift-1", sellCash("5000"));
        asRoot();
        rewardsService.expire(company.getId());
        assertThat(points()).isEqualTo(11);

        jdbc.update("UPDATE gift_vouchers SET expires_on = CURRENT_DATE - 2");
        jdbc.update("UPDATE sales_invoices SET finalised_at = now() - INTERVAL '13 months' "
                + "WHERE uid = ?", sold.uid());
        jdbc.update("UPDATE customer_point_entries SET created_at = now() - INTERVAL '13 months'");
        refused(() -> saleService.processSale(null, sale(walkInId, soap, "1",
                voucher(gift.code(), "5000"), cash("6800"))), "VOUCHER_EXPIRED");

        rewardsService.expire(company.getId());

        assertThat(points()).isZero();
        assertThat(voucherService.check(gift.code()).status()).isEqualTo("EXPIRED");
        assertThat(voucherService.check(gift.code()).balance()).isEqualByComparingTo("0");
        booksAgree();
    }

    @Test
    void anotherCompanysCustomersVouchersAndSettings_areRefused() {
        switchOn(false);
        asCashier();
        SoldVoucherDto gift = voucherService.sell("gift-1", sellCash("5000"));
        Organisation other = organisations.save(new Organisation("Other Org"));
        Company theirs = companies.save(new Company(other, "OTHER", "Other Co"));
        RequestContext.set(new RequestContext.Principal(
                cashierId, "reward_cashier", false, theirs.getId(), branch.getId(), null));

        refused(() -> voucherService.check(gift.code()), "VOUCHER_NOT_FOUND");
        assertThatThrownBy(() -> voucherService.cancel(gift.uid(), "not mine"))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> rewardsService.points(customerUid))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> rewardsService.settings(company.getUid()))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> rewardsService.forTill(company.getId(), customerId))
                .isInstanceOf(RuntimeException.class);
    }

    // ---- helpers ----------------------------------------------------------------

    private void switchOn(boolean refundToVoucher) {
        var principal = RequestContext.get();
        asRoot();
        rewardsService.saveSettings(company.getUid(), new RewardsSettingsDto(company.getUid(), true,
                new BigDecimal("1000"), BigDecimal.TEN, 1, 12, true, 12, refundToVoucher));
        RequestContext.set(principal);
    }

    private PosSaleRequest sale(Long customer, ProductDto product, String quantity,
                                PosSaleRequest.PosTender... tenders) {
        return new PosSaleRequest(sessionUid, customer, null, "TZS",
                List.of(new PosSaleRequest.LineItem(
                        product.id(), unitId, new BigDecimal(quantity), null, null)),
                tenders.length == 0 ? null : List.of(tenders), null, null);
    }

    private static PosSaleRequest.PosTender cash(String amount) {
        return new PosSaleRequest.PosTender(TenderType.CASH, new BigDecimal(amount),
                null, null, null, null, null);
    }

    private static PosSaleRequest.PosTender pointsTender(String amount) {
        return new PosSaleRequest.PosTender(TenderType.POINTS, new BigDecimal(amount),
                null, null, null, null, null);
    }

    private static PosSaleRequest.PosTender voucher(String code, String amount) {
        return new PosSaleRequest.PosTender(TenderType.VOUCHER, new BigDecimal(amount),
                null, null, null, null, null, null, code);
    }

    private SellVoucherRequest sellCash(String amount) {
        return new SellVoucherRequest(
                sessionUid, new BigDecimal(amount), TenderType.CASH, null, null);
    }

    private PosSaleReturnDto giveBack(SalesInvoiceDto sold, String lineUid, String quantity,
                                      boolean asVoucher, String key) {
        return returnService.returnItems(sold.uid(), key, new PosSaleReturnRequest(
                "changed their mind", null,
                List.of(new PosSaleReturnRequest.LineDto(lineUid, new BigDecimal(quantity))),
                null, asVoucher));
    }

    private static void refused(org.assertj.core.api.ThrowableAssert.ThrowingCallable call,
                                String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(PosSaleFlowException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    /** The same thing from two tills at once: whether each went through. */
    private List<Boolean> twice(Runnable call, String refusal) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService tills = Executors.newFixedThreadPool(2);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                results.add(tills.submit(() -> {
                    asCashier();
                    try {
                        start.await();
                        call.run();
                        return true;
                    } catch (PosSaleFlowException refused) {
                        assertThat(refused.getErrorCode()).isEqualTo(refusal);
                        return false;
                    } finally {
                        RequestContext.clear();
                    }
                }));
            }
            start.countDown();
            List<Boolean> done = new ArrayList<>();
            for (Future<Boolean> result : results) {
                done.add(result.get(60, TimeUnit.SECONDS));
            }
            return done;
        } finally {
            tills.shutdownNow();
        }
    }

    private int points() {
        return jdbc.queryForObject("SELECT loyalty_points FROM customers WHERE id = ?",
                Integer.class, customerId);
    }

    /**
     * Every journal balances, and what the books say is owed on points and vouchers equals what
     * customers hold.
     */
    private void booksAgree() {
        var principal = RequestContext.get();
        drain();
        RequestContext.set(principal);
        assertThat(jdbc.queryForList("SELECT entry_id FROM journal_lines GROUP BY entry_id "
                + "HAVING SUM(debit_amount) <> SUM(credit_amount)", Long.class)).isEmpty();
        assertThat(owed("POINTS_PAYABLE")).as("points owed")
                .isEqualByComparingTo(jdbc.queryForObject(
                        "SELECT COALESCE(SUM(loyalty_points), 0) * 10 FROM customers",
                        BigDecimal.class));
        assertThat(owed("VOUCHERS_PAYABLE")).as("vouchers owed")
                .isEqualByComparingTo(jdbc.queryForObject(
                        "SELECT COALESCE(SUM(balance_amount), 0) FROM gift_vouchers",
                        BigDecimal.class));
    }

    private BigDecimal owed(String key) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(l.credit_amount - l.debit_amount), 0) "
                + "FROM journal_lines l JOIN gl_configs g ON g.account_id = l.account_id "
                + "WHERE g.config_key = ?", BigDecimal.class, key);
    }

    private void drain() {
        for (int round = 0; round < 100; round++) {
            var next = domainEventRepo.findAll().stream()
                    .filter(e -> DomainEventStatus.PENDING == e.getStatus())
                    .map(DomainEvent::getId)
                    .sorted()
                    .findFirst();
            if (next.isEmpty()) {
                break;
            }
            RequestContext.clear();
            dispatcher.dispatchOne(next.get());
        }
        assertThat(domainEventRepo.findAll()).extracting(DomainEvent::getStatus)
                .containsOnly(DomainEventStatus.DISPATCHED);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private ProductDto stocked(String name, String price, String cost) {
        ProductDto dto = productService.create(new CreateProductRequest(company.getUid(), null, name,
                null, ProductType.GOODS, true, true, unitUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null));
        productService.setPrice(dto.uid(),
                new SetProductPriceRequest(priceListUid, new MoneyDto(price, "TZS")));
        txTemplate.execute(s -> {
            outboxPublisher.publish(DomainEventType.STOCK_RECEIVED,
                    DomainEventType.AGG_GOODS_RECEIPT, dto.id(), dto.uid(), company.getId(),
                    branch.getId(), new com.erp.modules.stock.domain.dto.StockReceivedPayload(
                            dto.uid(), company.getId(), branch.getId(), Instant.now(),
                            List.of(new com.erp.modules.stock.domain.dto.StockReceivedPayload
                                    .LineItem(dto.id(), dto.uid(), null, new BigDecimal("500"),
                                    new BigDecimal(cost)))));
            return null;
        });
        dispatcher.dispatchOne(pendingEvent(DomainEventType.STOCK_RECEIVED, dto.uid()));
        return dto;
    }

    private Long pendingEvent(String eventType, String aggregateUid) {
        return domainEventRepo.findAll().stream()
                .filter(e -> eventType.equals(e.getEventType()))
                .filter(e -> aggregateUid.equals(e.getAggregateUid()))
                .filter(e -> DomainEventStatus.PENDING == e.getStatus())
                .reduce((x, y) -> y)
                .map(DomainEvent::getId)
                .orElseThrow(() -> new AssertionError("No pending event: " + eventType));
    }

    private void asRoot() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "reward_root", true, company.getId(), branch.getId(), null));
    }

    private void asCashier() {
        RequestContext.set(new RequestContext.Principal(
                cashierId, "reward_cashier", false, company.getId(), branch.getId(), null));
    }
}
