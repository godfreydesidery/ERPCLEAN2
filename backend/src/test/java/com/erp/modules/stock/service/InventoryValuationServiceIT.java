package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.ap.service.ApGlSeeder;
import com.erp.modules.ap.service.BillMatchService;
import com.erp.modules.ap.service.SupplierBillService;
import com.erp.modules.ap.domain.dto.BillLineRequest;
import com.erp.modules.ap.domain.dto.BillMatchResultDto;
import com.erp.modules.ap.domain.dto.EnterBillRequest;
import com.erp.modules.ap.domain.dto.SupplierBillDto;
import com.erp.modules.ap.domain.enums.BillMatchStatus;
import com.erp.modules.ap.domain.enums.SupplierBillStatus;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.repository.GlConfigRepository;
import com.erp.modules.gl.repository.JournalEntryRepository;
import com.erp.modules.gl.repository.JournalLineRepository;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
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
import com.erp.modules.products.domain.dto.AddComponentRequest;
import com.erp.modules.products.domain.dto.CreatePriceListRequest;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.CreateUnitOfMeasureRequest;
import com.erp.modules.products.domain.dto.UnitOfMeasureDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.service.PriceListService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.products.service.UnitOfMeasureService;
import com.erp.modules.purchases.domain.dto.AddPurchaseOrderLineRequest;
import com.erp.modules.purchases.domain.dto.CreateGoodsReceiptRequest;
import com.erp.modules.purchases.domain.dto.CreatePurchaseOrderRequest;
import com.erp.modules.purchases.domain.dto.GoodsReceiptDto;
import com.erp.modules.purchases.domain.dto.GoodsReceiptLineRequest;
import com.erp.modules.purchases.domain.dto.PurchaseOrderDto;
import com.erp.modules.purchases.service.GoodsReceiptService;
import com.erp.modules.purchases.service.PurchaseOrderService;
import com.erp.modules.sales.domain.dto.AddInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.CreateSalesInvoiceRequest;
import com.erp.modules.sales.domain.dto.FinaliseInvoiceRequest;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.UpdateSalesSettingsRequest;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
import com.erp.modules.sales.service.SalesInvoiceService;
import com.erp.modules.sales.service.SalesSettingsService;
import com.erp.modules.sales.service.TaxRateSeeder;
import com.erp.modules.stock.domain.dto.AdjustStockRequest;
import com.erp.modules.stock.domain.dto.OpeningBalanceRequest;
import com.erp.modules.stock.domain.dto.SetOpeningValuationRequest;
import com.erp.modules.stock.domain.dto.StockReceivedPayload;
import com.erp.modules.stock.domain.dto.StockReceiptVoidedPayload;
import com.erp.modules.stock.domain.dto.StockValuationReportDto;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.domain.enums.AdjustmentReason;
import com.erp.modules.stock.domain.entity.StockLocation;
import com.erp.modules.stock.domain.enums.LocationType;
import com.erp.modules.stock.repository.StockLocationRepository;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.platform.common.domain.MasterStatus;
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
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Integration tests for inventory valuation and COGS (ADR-0020, FR-INV/BR-INV).
 *
 * <p>Acceptance bars covered:
 * <ol>
 *   <li>BR-INV-01 (a): first goods receipt sets avg_cost = receipt cost; posts DR Inventory/CR GRNI.</li>
 *   <li>BR-INV-01 (b): 2nd receipt at different cost → weighted average ((oldVal+qty×cost)/newQty, 4dp HALF_UP).</li>
 *   <li>BR-INV-01 edge: zero-cost receipt accepted — does not blow up, avg drags to zero.</li>
 *   <li>ADR-0020 D-9 / GRNI-clear: goods bill-match → DR GRNI/CR AP; GRNI nets to zero.</li>
 *   <li>Mixed bill: goods lines → DR GRNI; service lines → DR PURCHASES; balanced.</li>
 *   <li>BR-INV-03: sale → DR COGS/CR Inventory at qty × avg; on_hand_value tracks.</li>
 *   <li>BR-INV-03 BOM: composed product → one COGS leg per stockable component at its own avg.</li>
 *   <li>BR-INV-03 edge: null avg_cost → COGS leg skipped, qty still deducts (no crash).</li>
 *   <li>BR-INV-05 (sale void): DR Inventory/CR COGS at original cost; avg_cost unchanged.</li>
 *   <li>BR-INV-05 (receipt void): DR GRNI/CR Inventory at original cost; avg re-derived.</li>
 *   <li>BR-INV-07: setOpeningValue sets avg_cost + posts DR Inventory/CR OBE; once-per-product guard.</li>
 *   <li>BR-INV-06 (headline recon): report's Σ on_hand_value == GL 1300 balance (ties == true).</li>
 *   <li>BR-INV-09/D-7: adjustment decrease → DR STOCK_ADJUSTMENT/CR Inventory at avg.</li>
 *   <li>Idempotency: re-dispatching the same STOCK.RECEIVED event does NOT double-count.</li>
 * </ol>
 *
 * <p>Dispatch is synchronous via {@link DomainEventDispatcher#dispatchOne} — no sleeps.
 * Account IDs are resolved from {@link GlConfigRepository} directly (no MANDATORY-TX constraint).
 */
class InventoryValuationServiceIT extends PostgresIntegrationTest {

    // ---- IAM / org ----
    @Autowired private OrganisationRepository  organisations;
    @Autowired private CompanyRepository       companies;
    @Autowired private BranchRepository        branches;
    @Autowired private AppUserRepository       users;
    @Autowired private PasswordEncoder         passwordEncoder;
    @Autowired private IamTestData             testData;

    // ---- GL infra ----
    @Autowired private ChartOfAccountService   chartOfAccountService;
    @Autowired private FiscalCalendarService   fiscalCalendarService;
    @Autowired private GlConfigService         glConfigService;
    @Autowired private GlConfigRepository      glConfigRepo;
    @Autowired private JournalLineRepository   journalLines;
    @Autowired private JournalEntryRepository  journalEntryRepo;
    @Autowired private com.erp.modules.gl.service.GlPostingExceptionService postingExceptions;

    // ---- AP ----
    @Autowired private ApGlSeeder              apGlSeeder;
    @Autowired private SupplierBillService     billService;
    @Autowired private BillMatchService        matchService;
    @Autowired private SupplierService         supplierService;
    @Autowired private com.erp.modules.ap.repository.SupplierBillRepository billRepo;

    // ---- Purchases (real PO + GR behind a goods bill — see purchaseAndReceive) ----
    @Autowired private PurchaseOrderService    poService;
    @Autowired private GoodsReceiptService     grService;

    // ---- Stock ----
    @Autowired private InventoryGlSeeder           invGlSeeder;
    @Autowired private InventoryValuationService   inventoryValuationService;
    @Autowired private StockValuationQuery         valuationQuery;
    @Autowired private StockService                stockService;
    @Autowired private StockOnHandRepository       stockOnHandRepo;
    @Autowired private StockLocationRepository     stockLocationRepo;
    @Autowired private LocationResolver            locationResolver;
    @Autowired private com.erp.modules.stock.repository.StockMovementRepository stockMovementRepo;

    // ---- Products / Parties / Sales ----
    @Autowired private ProductService          productService;
    @Autowired private PriceListService        priceListService;
    @Autowired private UnitOfMeasureService    unitService;
    @Autowired private CustomerService         customerService;
    @Autowired private AgentService            agentService;
    @Autowired private SalesInvoiceService     salesInvoiceService;
    @Autowired private SalesSettingsService    salesSettingsService;
    @Autowired private TaxRateSeeder           taxRateSeeder;

    // ---- Events ----
    @Autowired private DomainEventRepository   domainEventRepo;
    @Autowired private DomainEventDispatcher   dispatcher;
    @Autowired private OutboxPublisher         outboxPublisher;
    @Autowired private TransactionTemplate     txTemplate;

    // ---- Per-test fixtures ----
    private Company company;
    private Branch  branch;
    private Long    rootId;
    private String  pcsUid;
    private String  priceListUid;
    private String  supplierUid;
    private String  customerUid;
    private String  agentUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();

        Organisation org = organisations.save(new Organisation("InvVal IT Org"));
        company = companies.save(new Company(org, "INVV", "InvVal IT Co"));
        branch  = branches.save(new Branch(company, "INVV1", "InvVal IT Branch"));

        AppUser root = new AppUser("invval_root", passwordEncoder.encode("InvV@l1!Xx"), "InvVal Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root   = users.save(root);
        rootId = root.getId();

        setCtx();

        // GL foundations
        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        apGlSeeder.seedDefaults(company.getId());      // 5150 PURCHASES + 3100 OBE
        invGlSeeder.seedDefaults(company.getId());     // 2150 GRNI + 5160 STOCK_ADJUSTMENT

        // Products / Sales foundations
        taxRateSeeder.seedDefaults(company.getId());

        pcsUid = unitService.create(
                new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces")).uid();

        priceListUid = priceListService.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();

        // Party fixtures
        supplierUid = supplierService.create(new CreateSupplierRequest(
                company.getId(), PartyType.INDIVIDUAL, "InvVal Supplier",
                null, null, null, null, null, null, null, null, null, null, null, null,
                SupplierKind.GOODS, null, null)).uid();

        customerUid = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "InvVal Customer",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT, null, null, null)).uid();

        agentUid = agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "InvVal Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.EXTERNAL, null)).uid();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    // =========================================================================
    // BR-INV-01 (a): first goods receipt sets avg_cost = receipt cost
    //               + posts DR Inventory (1300) / CR GRNI (2150) at qty × cost
    // =========================================================================

    @Test
    void firstReceipt_setsAvgCostAndPostsInventoryGrniGl() {
        ProductDto product = stockableProduct("Widget-A");
        BigDecimal qty  = new BigDecimal("10");
        BigDecimal cost = new BigDecimal("500.00");

        Long eventId = publishReceiptEvent("RCPT-INV-001", product, qty, cost, 1L);
        dispatcher.dispatchOne(eventId);

        // avg_cost = receipt cost; on_hand_value = qty × cost
        StockOnHand soh = requireSoh(product.id());
        assertThat(soh.getAvgCost())
                .as("first receipt: avg_cost must equal receipt unit cost")
                .isEqualByComparingTo(cost);
        assertThat(soh.getOnHandValue())
                .as("on_hand_value = qty × cost = 5000")
                .isEqualByComparingTo(qty.multiply(cost).setScale(4, RoundingMode.HALF_UP));

        // GL: DR Inventory (1300) / CR GRNI (2150) at 5000
        BigDecimal expectedValue = new BigDecimal("5000");
        assertThat(inventoryBalance())
                .as("Inventory GL DR balance must equal receipt value")
                .isEqualByComparingTo(expectedValue);
        // GRNI is a CR-normal liability: net balance = DR - CR = 0 - 5000 = -5000
        assertThat(grniBalance().negate())
                .as("GRNI GL CR balance must equal receipt value")
                .isEqualByComparingTo(expectedValue);
    }

    // =========================================================================
    // BR-INV-01 (b): second receipt at different cost → weighted average
    // =========================================================================

    @Test
    void secondReceiptAtDifferentCost_computesWeightedAverage() {
        ProductDto product = stockableProduct("Widget-B");

        // Receipt 1: 10 @ 500 → value = 5000, avg = 500
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-WA-001", product,
                new BigDecimal("10"), new BigDecimal("500"), 1L));

        // Receipt 2: 5 @ 800 → new_value = 5000 + 4000 = 9000; new_avg = 9000/15
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-WA-002", product,
                new BigDecimal("5"), new BigDecimal("800"), 2L));

        BigDecimal expectedAvg = new BigDecimal("9000")
                .divide(new BigDecimal("15"), 4, RoundingMode.HALF_UP); // 600.0000

        StockOnHand soh = requireSoh(product.id());
        assertThat(soh.getAvgCost())
                .as("weighted-average after two receipts")
                .isEqualByComparingTo(expectedAvg);
        assertThat(soh.getOnHandValue())
                .as("on_hand_value = 5000 + 4000 = 9000")
                .isEqualByComparingTo(new BigDecimal("9000").setScale(4, RoundingMode.HALF_UP));
        assertThat(soh.getQuantity())
                .isEqualByComparingTo(new BigDecimal("15"));
    }

    // =========================================================================
    // BR-INV-01 edge: zero-cost receipt accepted — does not blow up
    // =========================================================================

    @Test
    void zeroCostReceipt_acceptedWithoutException_avgDragsToZero() {
        ProductDto product = stockableProduct("ZeroCost-Widget");

        Long ev = publishReceiptEvent("RCPT-ZERO-001", product,
                new BigDecimal("5"), BigDecimal.ZERO, 1L);

        // Must not throw
        dispatcher.dispatchOne(ev);

        StockOnHand soh = requireSoh(product.id());
        assertThat(soh.getQuantity()).isEqualByComparingTo(new BigDecimal("5"));
        assertThat(soh.getAvgCost()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    // =========================================================================
    // ADR-0020 D-9: AP bill-match GRNI clear
    // goods bill → DR GRNI / CR AP (not DR PURCHASES)
    // =========================================================================

    @Test
    void billMatchOnGoodsBill_clearGrni_drGrniCrAp() {
        ProductDto product = stockableProduct("GrniWidget");
        BigDecimal qty  = new BigDecimal("10");
        BigDecimal cost = new BigDecimal("1000.00");

        // 1. Real order → real receipt → DR Inventory / CR GRNI 10 000
        PurchaseChain chain = purchaseAndReceive(product, qty, cost);
        assertThat(grniBalance()).isEqualByComparingTo(new BigDecimal("-10000").setScale(4, RoundingMode.HALF_UP));

        // 2. Enter a bill against that order and that receipt line (goods line)
        SupplierBillDto bill = billService.enterBill(new EnterBillRequest(
                company.getUid(), supplierUid, "INV-GRNI-001",
                chain.poUid(), LocalDate.now(), LocalDate.now().plusDays(30),
                BigDecimal.ZERO, "TZS", null,
                List.of(new BillLineRequest(null, chain.poLineUid(), chain.grLineUid(), "Widget goods",
                        qty, cost))));

        // 3. Match → must DR GRNI / CR AP (ADR-0020 D-9)
        BillMatchResultDto result = matchService.runMatch(bill.uid());
        assertThat(result.billStatus()).isEqualTo(SupplierBillStatus.MATCHED);

        // GRNI nets to zero: receipt CR 10 000 + bill-match DR 10 000 = 0
        assertThat(grniBalance())
                .as("GRNI must net to zero after goods bill is matched (ADR-0020 D-9)")
                .isEqualByComparingTo(BigDecimal.ZERO);

        // AP: credited full amount
        assertThat(apBalance().negate())
                .as("AP control must be credited the bill amount")
                .isEqualByComparingTo(cost.multiply(qty));
    }

    // =========================================================================
    // Mixed bill: goods lines → GRNI; service lines → PURCHASES; balanced
    // =========================================================================

    /**
     * The GL split on a bill that carries BOTH a received goods line and an unreceivable service
     * charge: the goods net clears GRNI, the service net hits PURCHASES, and AP is credited the
     * whole thing.
     *
     * <p><b>Why this one goes through acceptVariance and the two around it do not.</b> A bill that
     * names a purchase order holds EVERY line that cannot be resolved against it — not only its
     * goods lines. That is deliberate and separately pinned:
     * {@code BillMatchFailClosedTest.runMatch_billOnPurchaseOrderWithNoLineLinks_holdsAndDoesNotPost}
     * asserts that exact shape is HELD and must not post. So a service charge sitting on a
     * PO-backed bill is held by design, and a reviewer accepting it is the product's supported
     * route — the only route — to a matched mixed bill. Verified empirically: with the service line
     * left to match on its own the bill stays HELD and GRNI keeps the receipt's credit at -10 000.
     *
     * <p>This is NOT accept-variance papering over a failed control. The goods line matches
     * cleanly on real order and receipt facts (asserted below); only the genuine service charge —
     * the line there is nothing to compare against — needs the reviewer. The accounting bar the
     * test exists for is untouched: GRNI nets to zero, PURCHASES takes 3 000, AP takes 13 000.
     *
     * <p><b>Open design question for the owner</b> (see the report): {@code postMatchedBillToGl}
     * routes GRNI vs PURCHASES per line, so it clearly anticipates mixed bills, but
     * {@code evaluate}'s header-level purchase-link test makes a cleanly-matched mixed bill
     * unreachable. Supplier invoices quoting a PO plus a freight line are ordinary, and every one
     * of them will land on a reviewer's desk.
     */
    @Test
    void billMatchMixedBill_goodsLinesGrni_serviceLinesUsePurchases_balanced() {
        ProductDto goodsProd = stockableProduct("MixedGoods");
        BigDecimal goodsQty  = new BigDecimal("5");
        BigDecimal goodsCost = new BigDecimal("2000.00");

        // Order + receive the goods portion for real
        PurchaseChain chain = purchaseAndReceive(goodsProd, goodsQty, goodsCost);

        BigDecimal serviceAmt = new BigDecimal("3000.00");

        SupplierBillDto bill = billService.enterBill(new EnterBillRequest(
                company.getUid(), supplierUid, "INV-MIXED-001",
                chain.poUid(), LocalDate.now(), LocalDate.now().plusDays(30),
                BigDecimal.ZERO, "TZS", null,
                List.of(
                        // goods line — order + receipt line both linked, so the 3-way control runs
                        new BillLineRequest(null, chain.poLineUid(), chain.grLineUid(), "Goods Widget",
                                goodsQty, goodsCost),
                        // service line — nothing on this order to compare it against
                        new BillLineRequest(null, null, null, "Consulting",
                                BigDecimal.ONE, serviceAmt))));

        BillMatchResultDto firstPass = matchService.runMatch(bill.uid());

        // The goods line passed a REAL comparison — that is what makes the GRNI leg below honest.
        BillMatchResultDto.LineMatchDto goodsLine = firstPass.lineResults().get(0);
        assertThat(goodsLine.matchStatus())
                .as("the goods line must match on real order + receipt facts, not by default")
                .isEqualTo(BillMatchStatus.MATCHED);
        assertThat(goodsLine.comparisonPerformed())
                .as("both legs of the 3-way control actually ran on the goods line")
                .isTrue();

        // ...and the bill is held on the service line alone, with nothing posted yet.
        assertThat(firstPass.billStatus()).isEqualTo(SupplierBillStatus.HELD);
        assertThat(firstPass.lineResults().get(1).matchStatus())
                .isNotEqualTo(BillMatchStatus.MATCHED);
        assertThat(grniBalance())
                .as("a held bill must not post — GRNI still carries the receipt's credit alone")
                .isEqualByComparingTo(new BigDecimal("-10000").setScale(4, RoundingMode.HALF_UP));

        // A reviewer accepts the service charge; the bill resolves and posts.
        String serviceLineUid = billService.getByUid(bill.uid()).lines().stream()
                .filter(l -> l.grLineUid() == null)
                .findFirst().orElseThrow().uid();
        BillMatchResultDto posted = matchService.acceptVariance(bill.uid(), serviceLineUid);
        assertThat(posted.billStatus()).isEqualTo(SupplierBillStatus.MATCHED);

        // GRNI: receipt CR 10 000 + match DR 10 000 = 0
        assertThat(grniBalance())
                .as("GRNI must be zero after goods portion matched")
                .isEqualByComparingTo(BigDecimal.ZERO);

        // PURCHASES: DR 3000 from service line
        assertThat(purchasesBalance())
                .as("PURCHASES account debited for service line")
                .isEqualByComparingTo(serviceAmt);

        // AP: CR = goods + service = 10 000 + 3000 = 13 000
        BigDecimal totalBill = goodsQty.multiply(goodsCost).add(serviceAmt);
        assertThat(apBalance().negate())
                .as("AP control credits the full bill amount")
                .isEqualByComparingTo(totalBill);
    }

    // =========================================================================
    // BR-INV-03: sale → DR COGS (5100) / CR Inventory (1300) at qty × avg
    // =========================================================================

    @Test
    void saleIssue_debitsCogs_creditsInventory_atAvgCost() {
        ProductDto product = stockableProduct("CogsWidget");
        BigDecimal receiptQty  = new BigDecimal("20");
        BigDecimal receiptCost = new BigDecimal("600.00");

        dispatcher.dispatchOne(publishReceiptEvent("RCPT-COGS-001", product, receiptQty, receiptCost, 1L));

        BigDecimal avg = requireSoh(product.id()).getAvgCost(); // 600

        // Sell 5
        BigDecimal sellQty = new BigDecimal("5");
        SalesInvoiceDto draft = makeSaleInvoice(product.uid(), sellQty);
        salesInvoiceService.finalise(draft.uid(), new FinaliseInvoiceRequest());
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED));

        BigDecimal expectedCogs = sellQty.multiply(avg).setScale(4, RoundingMode.HALF_UP); // 3000

        assertThat(cogsBalance())
                .as("COGS DR balance must equal qty × avg_cost")
                .isEqualByComparingTo(expectedCogs);

        // Inventory net: receipt DR 12000 − COGS CR 3000 = 9000
        BigDecimal expectedInvNet = receiptQty.multiply(receiptCost)
                .subtract(expectedCogs)
                .setScale(4, RoundingMode.HALF_UP);
        assertThat(inventoryBalance())
                .as("Inventory GL net balance after receipt and issue")
                .isEqualByComparingTo(expectedInvNet);

        // on_hand_value must mirror the GL balance
        assertThat(requireSoh(product.id()).getOnHandValue())
                .as("on_hand_value must equal Inventory GL net balance")
                .isEqualByComparingTo(expectedInvNet);
    }

    // =========================================================================
    // BR-INV-03 BOM: composed product → one COGS leg per stockable component
    // =========================================================================

    @Test
    void saleIssueComposedProduct_cogsLegPerComponent() {
        ProductDto comp1    = stockableProduct("BomComp1");
        ProductDto comp2    = stockableProduct("BomComp2");
        ProductDto composed = stockableProduct("BomComposed");

        productService.addComponent(composed.uid(),
                new AddComponentRequest(comp1.uid(), new BigDecimal("2")));
        productService.addComponent(composed.uid(),
                new AddComponentRequest(comp2.uid(), new BigDecimal("3")));

        // Receive both components
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-BOM-C1", comp1,
                new BigDecimal("20"), new BigDecimal("100"), 1L));
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-BOM-C2", comp2,
                new BigDecimal("30"), new BigDecimal("200"), 2L));

        assertThat(requireSoh(comp1.id()).getAvgCost()).isEqualByComparingTo(new BigDecimal("100"));
        assertThat(requireSoh(comp2.id()).getAvgCost()).isEqualByComparingTo(new BigDecimal("200"));

        // Sell 2 composed → comp1 ×4 @ 100 = 400, comp2 ×6 @ 200 = 1200 → total COGS 1600
        SalesInvoiceDto draft = makeSaleInvoice(composed.uid(), new BigDecimal("2"));
        salesInvoiceService.finalise(draft.uid(), new FinaliseInvoiceRequest());
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED));

        assertThat(cogsBalance())
                .as("COGS must reflect cost of all BOM components")
                .isEqualByComparingTo(new BigDecimal("1600"));

        // Each component's on_hand_value decreased by cost of issued qty
        assertThat(requireSoh(comp1.id()).getOnHandValue())
                .as("comp1 on_hand_value = 20×100 − 4×100 = 1600")
                .isEqualByComparingTo(new BigDecimal("1600").setScale(4, RoundingMode.HALF_UP));
        assertThat(requireSoh(comp2.id()).getOnHandValue())
                .as("comp2 on_hand_value = 30×200 − 6×200 = 4800")
                .isEqualByComparingTo(new BigDecimal("4800").setScale(4, RoundingMode.HALF_UP));
    }

    // =========================================================================
    // BR-INV-03 edge: null avg_cost → COGS leg skipped, qty still deducts (no crash)
    // =========================================================================

    @Test
    void saleIssue_nullAvgCost_cogsLegSkippedQtyStillDeducts() {
        // Product created but never received → avg_cost remains null
        ProductDto product = stockableProduct("NoCostWidget");

        // Deliberate backorder opt-in: an unreceived product is precisely the fixture this D-2 edge
        // needs, and NegativeStockGuard would otherwise block the sale before it could finalise.
        setCtx();
        salesSettingsService.update(new UpdateSalesSettingsRequest(
                company.getUid(), false, null, "TZS", true));

        setCtx();
        SalesInvoiceDto draft = makeSaleInvoice(product.uid(), new BigDecimal("3"));
        salesInvoiceService.finalise(draft.uid(), new FinaliseInvoiceRequest());

        // Must not throw — COGS leg is skipped per D-2 edge
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED));

        // Quantity deducted
        StockOnHand soh = requireSoh(product.id());
        assertThat(soh.getQuantity())
                .as("quantity must be deducted even when avg_cost is null")
                .isEqualByComparingTo(new BigDecimal("-3"));

        // COGS GL: no posting made (balance stays at zero in this isolated test run)
        assertThat(cogsBalance())
                .as("COGS must remain zero when no avg_cost exists")
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    // =========================================================================
    // BR-INV-05 (sale void): DR Inventory/CR COGS at original issue value; avg_cost unchanged
    // =========================================================================

    @Test
    void saleReversal_restoresInventoryAtOriginalCost_avgUnchanged() {
        ProductDto product = stockableProduct("VoidCogs-Widget");

        dispatcher.dispatchOne(publishReceiptEvent("RCPT-VOID-001", product,
                new BigDecimal("10"), new BigDecimal("500"), 1L));

        BigDecimal avgBeforeIssue  = requireSoh(product.id()).getAvgCost();  // 500
        BigDecimal valueBeforeIssue = requireSoh(product.id()).getOnHandValue(); // 5000

        // Sell 4
        SalesInvoiceDto draft = makeSaleInvoice(product.uid(), new BigDecimal("4"));
        salesInvoiceService.finalise(draft.uid(), new FinaliseInvoiceRequest());
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED));

        // Void the sale
        salesInvoiceService.voidInvoice(draft.uid(), new VoidInvoiceRequest("test void"));
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_VOIDED));

        StockOnHand soh = requireSoh(product.id());

        assertThat(soh.getOnHandValue())
                .as("on_hand_value must be fully restored after reversal")
                .isEqualByComparingTo(valueBeforeIssue);
        assertThat(soh.getAvgCost())
                .as("avg_cost must be unchanged after issue + reversal")
                .isEqualByComparingTo(avgBeforeIssue);

        // COGS net = 0 (issue DR cancelled by reversal CR)
        assertThat(cogsBalance())
                .as("COGS GL must net to zero after void")
                .isEqualByComparingTo(BigDecimal.ZERO);

        // Inventory net = original receipt value (issue + reversal cancel each other)
        assertThat(inventoryBalance())
                .as("Inventory GL must equal receipt value after void cancels the issue")
                .isEqualByComparingTo(new BigDecimal("5000").setScale(4, RoundingMode.HALF_UP));
    }

    // =========================================================================
    // BR-INV-05 (receipt void): DR GRNI / CR Inventory at original cost; avg re-derived
    // =========================================================================

    @Test
    void receiptReversal_backsOutAvgCostAndGl() {
        ProductDto product = stockableProduct("RcptReverse-Widget");

        // Receipt: 10 @ 500 → avg = 500, value = 5000
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-REV-001", product,
                new BigDecimal("10"), new BigDecimal("500"), 1L));

        assertThat(requireSoh(product.id()).getAvgCost()).isEqualByComparingTo(new BigDecimal("500"));

        // Void the receipt
        StockReceiptVoidedPayload voidPayload = new StockReceiptVoidedPayload(
                "RCPT-REV-001", company.getId(), branch.getId(),
                List.of(new StockReceiptVoidedPayload.LineItem(
                        product.id(), product.uid(), null, new BigDecimal("10"))));
        txTemplate.execute(s -> {
            outboxPublisher.publish(DomainEventType.STOCK_RECEIPT_VOIDED,
                    DomainEventType.AGG_GOODS_RECEIPT, 99L, "RCPT-REV-001",
                    company.getId(), branch.getId(), voidPayload);
            return null;
        });
        dispatcher.dispatchOne(pendingEvent(DomainEventType.STOCK_RECEIPT_VOIDED));

        StockOnHand soh = requireSoh(product.id());
        assertThat(soh.getQuantity())
                .as("quantity must return to zero after receipt reversal")
                .isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(soh.getOnHandValue())
                .as("on_hand_value must return to zero after receipt reversal")
                .isEqualByComparingTo(BigDecimal.ZERO);

        // Inventory GL: DR 5000 (receipt) + CR 5000 (reversal) = 0
        assertThat(inventoryBalance())
                .as("Inventory GL must net to zero after receipt reversal")
                .isEqualByComparingTo(BigDecimal.ZERO);

        // GRNI GL: CR 5000 (receipt) + DR 5000 (reversal) = 0
        assertThat(grniBalance())
                .as("GRNI GL must net to zero after receipt reversal")
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    // =========================================================================
    // BR-INV-07: setOpeningValue sets avg_cost + posts DR Inventory/CR OBE
    // and rejects a second call (once-per-product guard).
    // =========================================================================

    @Test
    void setOpeningValue_setsAvgAndPostsGl_oncePer_productGuard() {
        ProductDto product = stockableProduct("OBEWidget");

        // Set quantity-only opening balance — avg_cost stays null after this
        stockService.openingBalance(
                new OpeningBalanceRequest(product.uid(), new BigDecimal("50"), null));

        StockOnHand sohAfterQty = requireSoh(product.id());
        assertThat(sohAfterQty.getAvgCost())
                .as("avg_cost must remain null after qty-only opening balance")
                .isNull();

        // Set opening valuation: unit cost 200 → value = 50 × 200 = 10000
        setCtx();
        var obeResult = inventoryValuationService.setOpeningValue(
                new SetOpeningValuationRequest(sohAfterQty.getUid(), new BigDecimal("200")),
                LocalDate.now());

        assertThat(obeResult.openingCost())
                .isEqualByComparingTo(new BigDecimal("200"));
        assertThat(obeResult.openingValue())
                .isEqualByComparingTo(new BigDecimal("10000"));
        assertThat(obeResult.glEntryUid())
                .as("GL entry must be posted for opening valuation")
                .isNotBlank();

        // avg_cost now set
        assertThat(requireSoh(product.id()).getAvgCost())
                .isEqualByComparingTo(new BigDecimal("200"));

        // GL: DR Inventory / CR OBE each 10 000
        assertThat(inventoryBalance())
                .as("Inventory GL debited by opening value")
                .isEqualByComparingTo(new BigDecimal("10000").setScale(4, RoundingMode.HALF_UP));
        assertThat(obeBalance().negate())
                .as("Opening Balance Equity GL credited by opening value")
                .isEqualByComparingTo(new BigDecimal("10000").setScale(4, RoundingMode.HALF_UP));

        // Second call must be rejected (once-per-product guard BR-INV-07)
        SetOpeningValuationRequest secondRequest =
                new SetOpeningValuationRequest(sohAfterQty.getUid(), new BigDecimal("300"));
        LocalDate today = LocalDate.now();
        assertThatThrownBy(() -> inventoryValuationService.setOpeningValue(secondRequest, today))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already has an opening valuation");
    }

    // =========================================================================
    // STK-08 / OPN-01 + PRD-07 / LSF-09: opening balance in cartons, with a cost
    // =========================================================================

    @Test
    void openingBalance_inCartonsWithUnitCost_postsBaseQtyAndValuesItInTheSameTx() {
        ProductDto product = stockableProduct("CartonWidget");
        String ctnUid = cartonPack(product, "12");

        setCtx();
        stockService.openingBalance(new OpeningBalanceRequest(
                product.uid(), new BigDecimal("2"), null, ctnUid, new BigDecimal("24000")));

        StockOnHand soh = requireSoh(product.id());
        assertThat(soh.getQuantity()).isEqualByComparingTo("24");            // 2 × 12
        assertThat(soh.getAvgCost()).isEqualByComparingTo("2000");            // 24000 / 12
        assertThat(soh.getOnHandValue()).isEqualByComparingTo("48000");
        assertThat(inventoryBalance()).isEqualByComparingTo("48000");

        // Adjust out one carton: −12 pieces.
        setCtx();
        stockService.adjust(new AdjustStockRequest(product.uid(), new BigDecimal("-1"),
                AdjustmentReason.COUNT_CORRECTION, null, null, null, null, ctnUid));
        assertThat(requireSoh(product.id()).getQuantity()).isEqualByComparingTo("12");
    }

    @Test
    void openingBalance_withoutCost_usesTheProductCost() {
        setCtx();
        ProductDto product = productService.create(new CreateProductRequest(
                company.getUid(), null, "CostedWidget", null,
                ProductType.GOODS, true, true, pcsUid, new MoneyDto("1800", "TZS"),
                VatStatus.STANDARD, null, null, null, null, null, null, null, null, null));

        setCtx();
        stockService.openingBalance(
                new OpeningBalanceRequest(product.uid(), new BigDecimal("10"), null));

        StockOnHand soh = requireSoh(product.id());
        assertThat(soh.getAvgCost()).isEqualByComparingTo("1800");
        assertThat(soh.getOnHandValue()).isEqualByComparingTo("18000");
    }

    @Test
    void openingBalance_unitNotOnTheProduct_isRefused() {
        ProductDto product = stockableProduct("NoPackWidget");
        setCtx();
        UnitOfMeasureDto box = unitService.create(
                new CreateUnitOfMeasureRequest(company.getUid(), "BOXX", "Box"));

        setCtx();
        assertThatThrownBy(() -> stockService.openingBalance(new OpeningBalanceRequest(
                product.uid(), BigDecimal.ONE, null, box.uid(), null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be used for NoPackWidget");
    }

    /** Adds a carton pack of {@code factor} base units to the product; returns the unit uid. */
    private String cartonPack(ProductDto product, String factor) {
        setCtx();
        UnitOfMeasureDto ctn = unitService.create(
                new CreateUnitOfMeasureRequest(company.getUid(), "CTN" + product.id(), "Carton"));
        setCtx();
        productService.addBulkPack(product.uid(),
                new com.erp.modules.products.domain.dto.CreateBulkPackRequest(
                        ctn.uid(), new BigDecimal(factor)));
        return ctn.uid();
    }

    // =========================================================================
    // BR-INV-06 (headline recon): Σ on_hand_value == GL 1300 Inventory balance
    // =========================================================================

    @Test
    void valuationReport_reconBarTies_afterReceiptSaleAndAdjust() {
        ProductDto p1 = stockableProduct("Recon-P1");
        ProductDto p2 = stockableProduct("Recon-P2");

        dispatcher.dispatchOne(publishReceiptEvent("RCPT-RC-001", p1,
                new BigDecimal("10"), new BigDecimal("400"), 1L));
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-RC-002", p2,
                new BigDecimal("20"), new BigDecimal("300"), 2L));

        SalesInvoiceDto draft = makeSaleInvoice(p1.uid(), new BigDecimal("3"));
        salesInvoiceService.finalise(draft.uid(), new FinaliseInvoiceRequest());
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED));

        // Adjustment on p2
        setCtx();
        stockService.adjust(new AdjustStockRequest(
                p2.uid(), new BigDecimal("-2"), AdjustmentReason.COUNT_CORRECTION, "test",
                null, null, null));

        // Re-read the report
        setCtx();
        StockValuationReportDto report = valuationQuery.report(company.getId());

        assertThat(report.recon().ties())
                .as("Σ on_hand_value must equal GL 1300 balance (BR-INV-06 headline recon)")
                .isTrue();
        assertThat(report.recon().difference())
                .as("reconciliation difference must be exactly zero")
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    // =========================================================================
    // BR-INV-09 / ADR-0020 D-7: adjustment decrease → DR STOCK_ADJUSTMENT / CR Inventory
    // =========================================================================

    @Test
    void adjustmentDecrease_postsStockAdjustmentGl() {
        ProductDto product = stockableProduct("AdjVal-Widget");

        // Receive 20 @ 300 → avg = 300, value = 6000
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-ADJ-001", product,
                new BigDecimal("20"), new BigDecimal("300"), 1L));

        // Adjust −5 (damage)
        setCtx();
        stockService.adjust(new AdjustStockRequest(
                product.uid(), new BigDecimal("-5"), AdjustmentReason.COUNT_CORRECTION, "breakage",
                null, null, null));

        // on_hand_value: 6000 − 5×300 = 4500
        assertThat(requireSoh(product.id()).getOnHandValue())
                .as("on_hand_value after adjustment decrease")
                .isEqualByComparingTo(new BigDecimal("4500").setScale(4, RoundingMode.HALF_UP));

        // GL: STOCK_ADJUSTMENT DR = 5 × 300 = 1500
        assertThat(stockAdjBalance())
                .as("STOCK_ADJUSTMENT DR must equal abs(qty) × avg_cost")
                .isEqualByComparingTo(new BigDecimal("1500").setScale(4, RoundingMode.HALF_UP));

        // Inventory: 6000 − 1500 = 4500
        assertThat(inventoryBalance())
                .as("Inventory GL net after receipt and adjustment decrease")
                .isEqualByComparingTo(new BigDecimal("4500").setScale(4, RoundingMode.HALF_UP));
    }

    // =========================================================================
    // FIX A regression: receipt-reversal that empties on-hand to zero keeps avg
    // (not avg=0) — ADR-0020 D-5 keep-last-known guard.
    // =========================================================================

    @Test
    void receiptReversal_emptyingOnHandToZero_keepsLastKnownAvg_notZero() {
        ProductDto product = stockableProduct("FixA-Widget");

        // Single receipt: 10 @ 400 → avg = 400, value = 4000
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-FIXA-001", product,
                new BigDecimal("10"), new BigDecimal("400"), 1L));

        StockOnHand afterReceipt = requireSoh(product.id());
        assertThat(afterReceipt.getAvgCost()).isEqualByComparingTo(new BigDecimal("400"));
        assertThat(afterReceipt.getQuantity()).isEqualByComparingTo(new BigDecimal("10"));

        // Void the entire receipt — post-reversal qty = 0
        StockReceiptVoidedPayload voidPayload = new StockReceiptVoidedPayload(
                "RCPT-FIXA-001", company.getId(), branch.getId(),
                List.of(new StockReceiptVoidedPayload.LineItem(
                        product.id(), product.uid(), null, new BigDecimal("10"))));
        txTemplate.execute(s -> {
            outboxPublisher.publish(DomainEventType.STOCK_RECEIPT_VOIDED,
                    DomainEventType.AGG_GOODS_RECEIPT, 1L, "RCPT-FIXA-001",
                    company.getId(), branch.getId(), voidPayload);
            return null;
        });
        dispatcher.dispatchOne(pendingEvent(DomainEventType.STOCK_RECEIPT_VOIDED));

        StockOnHand afterVoid = requireSoh(product.id());
        assertThat(afterVoid.getQuantity())
                .as("FIX A: quantity must be zero after full receipt reversal")
                .isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(afterVoid.getOnHandValue())
                .as("FIX A: on_hand_value must be zero after full receipt reversal")
                .isEqualByComparingTo(BigDecimal.ZERO);
        // KEY assertion: avg_cost kept at last-known (400), NOT reset to 0/null (D-5)
        assertThat(afterVoid.getAvgCost())
                .as("FIX A: avg_cost must be kept at last-known value (400) when qty empties to zero")
                .isEqualByComparingTo(new BigDecimal("400"));
    }

    // =========================================================================
    // FIX C: ADJUSTMENT movement carries non-null unit_cost + signed value_amount
    // =========================================================================

    @Test
    void adjustment_movementCarriesCost_unitCostAndValueNonNull() {
        ProductDto product = stockableProduct("FixC-Widget");

        // Receive 20 @ 250 → avg = 250, value = 5000
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-FIXC-001", product,
                new BigDecimal("20"), new BigDecimal("250"), 1L));

        // Adjust −3 (shrinkage)
        setCtx();
        com.erp.modules.stock.domain.dto.StockMovementDto movDto = stockService.adjust(
                new AdjustStockRequest(product.uid(), new BigDecimal("-3"),
                        AdjustmentReason.COUNT_CORRECTION, "test-fixc", null, null, null));

        // The ADJUSTMENT movement must carry unit_cost = 250 and value = −750
        com.erp.modules.stock.domain.entity.StockMovement adjMov =
                stockMovementRepo.findByUid(movDto.uid()).orElseThrow();
        assertThat(adjMov.getUnitCostAmount())
                .as("FIX C: ADJUSTMENT movement must have non-null unit_cost_amount = avg_cost")
                .isNotNull()
                .isEqualByComparingTo(new BigDecimal("250"));
        assertThat(adjMov.getValueAmount())
                .as("FIX C: ADJUSTMENT movement value = −(|qty| × avg) = −750")
                .isNotNull()
                .isEqualByComparingTo(new BigDecimal("-750"));

        // on_hand_value: 5000 − 3×250 = 4250
        assertThat(requireSoh(product.id()).getOnHandValue())
                .as("FIX C: on_hand_value must reflect adjustment cost")
                .isEqualByComparingTo(new BigDecimal("4250").setScale(4, RoundingMode.HALF_UP));
        // GL: STOCK_ADJUSTMENT DR = 750
        assertThat(stockAdjBalance())
                .as("FIX C: STOCK_ADJUSTMENT GL debited at avg_cost × |qty|")
                .isEqualByComparingTo(new BigDecimal("750").setScale(4, RoundingMode.HALF_UP));
    }

    // =========================================================================
    // FIX H: calling runMatch twice for the same bill posts only ONE GL journal
    // =========================================================================

    @Test
    void billMatch_runMatchTwice_postsOnlyOneJournalEntry() {
        ProductDto product = stockableProduct("FixH-Widget");
        BigDecimal qty  = new BigDecimal("5");
        BigDecimal cost = new BigDecimal("2000.00");

        // Order + receive for real
        PurchaseChain chain = purchaseAndReceive(product, qty, cost);

        // Enter a goods bill against that order and receipt line
        SupplierBillDto bill = billService.enterBill(new EnterBillRequest(
                company.getUid(), supplierUid, "INV-FIXH-001",
                chain.poUid(), LocalDate.now(), LocalDate.now().plusDays(30),
                BigDecimal.ZERO, "TZS", null,
                List.of(new BillLineRequest(null, chain.poLineUid(), chain.grLineUid(), "FIX H goods",
                        qty, cost))));

        // First match
        BillMatchResultDto r1 = matchService.runMatch(bill.uid());
        assertThat(r1.billStatus()).isEqualTo(SupplierBillStatus.MATCHED);

        assertThat(apBillJournalCount(bill.uid()))
                .as("FIX H: exactly one AP_BILL journal entry after first match")
                .isEqualTo(1L);

        // SECOND match — the thing this test is named for and never actually did.
        // runMatch refuses a bill that is already MATCHED, so reproduce the only way a second run
        // can happen: the bill is back on HELD (a re-review) and is matched again. Precedent:
        // BillMatchServiceIT.runMatch_idempotentBillNumber_reMatchDoesNotRenumber.
        var persisted = billRepo.findByUid(bill.uid()).orElseThrow();
        persisted.setStatus(SupplierBillStatus.HELD);
        billRepo.save(persisted);

        BillMatchResultDto r2 = matchService.runMatch(bill.uid());
        assertThat(r2.billStatus()).isEqualTo(SupplierBillStatus.MATCHED);

        assertThat(apBillJournalCount(bill.uid()))
                .as("FIX H: the second match must NOT post a second AP_BILL journal entry")
                .isEqualTo(1L);

        // AP balance: credited full amount (10 000) exactly once
        assertThat(apBalance().negate())
                .as("FIX H: AP credited exactly once — idempotency guard works")
                .isEqualByComparingTo(qty.multiply(cost));

        // GRNI still nets to zero — a double DR would push it positive.
        assertThat(grniBalance())
                .as("FIX H: GRNI cleared exactly once")
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    /** AP_BILL journal entries posted for one bill uid. */
    private long apBillJournalCount(String billUid) {
        return journalEntryRepo.findAll().stream()
                .filter(e -> com.erp.modules.gl.domain.enums.JournalSourceType.AP_BILL
                        .equals(e.getSourceType())
                        && billUid.equals(e.getSourceRef()))
                .count();
    }

    // =========================================================================
    // Idempotency: re-dispatching the same STOCK.RECEIVED does NOT double-count
    // =========================================================================

    @Test
    void reDispatchSameReceiptEvent_doesNotDoubleCountAvgOrValue() {
        ProductDto product = stockableProduct("Idem-Widget");

        Long eventId = publishReceiptEvent("RCPT-IDEM-001", product,
                new BigDecimal("10"), new BigDecimal("500"), 1L);

        // First dispatch
        dispatcher.dispatchOne(eventId);
        StockOnHand after1 = requireSoh(product.id());
        assertThat(after1.getQuantity()).isEqualByComparingTo(new BigDecimal("10"));
        assertThat(after1.getOnHandValue()).isEqualByComparingTo(new BigDecimal("5000").setScale(4, RoundingMode.HALF_UP));

        // Second dispatch of the exact same event id — must be a no-op
        dispatcher.dispatchOne(eventId);
        StockOnHand after2 = requireSoh(product.id());
        assertThat(after2.getQuantity())
                .as("quantity must NOT be doubled on re-dispatch")
                .isEqualByComparingTo(new BigDecimal("10"));
        assertThat(after2.getOnHandValue())
                .as("on_hand_value must NOT be doubled on re-dispatch")
                .isEqualByComparingTo(new BigDecimal("5000").setScale(4, RoundingMode.HALF_UP));
        assertThat(after2.getAvgCost())
                .as("avg_cost must NOT be re-computed on re-dispatch")
                .isEqualByComparingTo(new BigDecimal("500"));
    }

    // =========================================================================
    // Persona UAT C1 — a repeated product on ONE document must post EVERY line.
    //
    // Every line of a document shared the document's event uid as its source_event_uid, and
    // StockPostingService dedups on (source_event_uid, product_id). So the second line of the same
    // product looked like a redelivery of the first and was silently dropped — while the invoice
    // charged for both lines, COGS posted for both and on_hand_value was credited for both.
    // Live evidence before the fix: INV-0458 sold 3 + 4 of one product and left ONE −3 movement.
    //
    // The bar these tests hold: Σ movement quantity == Σ line quantity, and Σ movement value ==
    // the on_hand_value delta == the COGS posted. Ledger, valuation and GL must tell one story.
    // =========================================================================

    @Test
    void saleWithTwoLinesOfTheSameProduct_postsBothLines_andLedgerTiesToValuationAndGl() {
        ProductDto product = stockableProduct("RepeatLineWidget");
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-REPEAT-001", product,
                new BigDecimal("20"), new BigDecimal("600"), 1L));

        BigDecimal valueBefore = requireSoh(product.id()).getOnHandValue();   // 12 000
        BigDecimal cogsBefore  = cogsBalance();

        // One invoice, two lines, SAME product — a price-override split, the everyday shape.
        setCtx();
        SalesInvoiceDto draft = makeSaleInvoice(product.uid(), new BigDecimal("3"));
        setCtx();
        salesInvoiceService.addLine(draft.uid(),
                new AddInvoiceLineRequest(product.uid(), pcsUid, new BigDecimal("4"), null, null));

        setCtx();
        salesInvoiceService.finalise(draft.uid(), new FinaliseInvoiceRequest());

        // C2 half: the claim is taken synchronously at finalise, BEFORE the async deduction runs.
        StockOnHand atFinalise = requireSoh(product.id());
        assertThat(atFinalise.getQuantity())
                .as("stock is not deducted until the outbox handler runs")
                .isEqualByComparingTo(new BigDecimal("20"));
        assertThat(atFinalise.getReservedQty())
                .as("finalise must claim the sold quantity so a concurrent till cannot re-sell it")
                .isEqualByComparingTo(new BigDecimal("7"));

        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED));

        // (1) Quantity: BOTH lines moved. Before the fix this was 17 (only the 3 landed).
        StockOnHand after = requireSoh(product.id());
        assertThat(after.getQuantity())
                .as("on-hand must fall by the FULL invoiced quantity (3 + 4)")
                .isEqualByComparingTo(new BigDecimal("13"));

        // (2) Ledger: Σ movement quantity == Σ line quantity, across two distinct rows.
        List<com.erp.modules.stock.domain.entity.StockMovement> issues =
                stockMovementRepo.findBySourceDocumentUidAndMovementType(
                        draft.uid(), com.erp.modules.stock.domain.enums.MovementType.SALE_ISSUE);
        assertThat(issues).as("one movement row per invoice line").hasSize(2);
        assertThat(issues.stream()
                .map(com.erp.modules.stock.domain.entity.StockMovement::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add))
                .as("Σ movement quantity must equal Σ line quantity")
                .isEqualByComparingTo(new BigDecimal("-7"));
        assertThat(issues.stream()
                .map(com.erp.modules.stock.domain.entity.StockMovement::getSourceEventUid)
                .distinct().count())
                .as("each line needs its own idempotency key, or the backstop drops it")
                .isEqualTo(2L);

        // (3) Valuation: the on_hand_value delta equals Σ movement value (7 × 600 = 4200).
        BigDecimal ledgerValue = issues.stream()
                .map(com.erp.modules.stock.domain.entity.StockMovement::getValueAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(ledgerValue).isEqualByComparingTo(new BigDecimal("4200"));
        assertThat(valueBefore.subtract(after.getOnHandValue()))
                .as("on_hand_value delta must equal Σ movement value — the recon that broke")
                .isEqualByComparingTo(ledgerValue);

        // (4) GL: COGS matches the same figure.
        assertThat(cogsBalance().subtract(cogsBefore))
                .as("COGS posted must equal the value that actually left inventory")
                .isEqualByComparingTo(ledgerValue.setScale(4, RoundingMode.HALF_UP));

        // (5) C2 half: the claim is released by the same transaction that posts the movements.
        assertThat(after.getReservedQty())
                .as("the claim must lift exactly when the quantity falls")
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void receiptOfTheSameProductInTwoLots_landsBothLots() {
        ProductDto product = stockableProduct("TwoLotWidget");

        // A GRN receiving one product twice — two lots, two costs. Aggregating the lines would be
        // wrong here (lot and expiry differ per line), so each line needs its own posting key.
        StockReceivedPayload payload = new StockReceivedPayload(
                "RCPT-TWOLOT-001", company.getId(), branch.getId(), Instant.now(),
                List.of(
                        new StockReceivedPayload.LineItem(product.id(), product.uid(), null,
                                new BigDecimal("12"), new BigDecimal("300"),
                                "LOT-A", null, LocalDate.now().plusYears(1), List.of()),
                        new StockReceivedPayload.LineItem(product.id(), product.uid(), null,
                                new BigDecimal("8"), new BigDecimal("320"),
                                "LOT-B", null, LocalDate.now().plusMonths(3), List.of())));
        txTemplate.execute(s -> {
            outboxPublisher.publish(DomainEventType.STOCK_RECEIVED,
                    DomainEventType.AGG_GOODS_RECEIPT, 1L, "RCPT-TWOLOT-001",
                    company.getId(), branch.getId(), payload);
            return null;
        });
        BigDecimal inventoryBefore = inventoryBalance();
        dispatcher.dispatchOne(pendingEvent(DomainEventType.STOCK_RECEIVED));

        // Before the fix only LOT-A's 12 units landed, while the average and the DR INVENTORY leg
        // counted all 20 — inventory debited for goods that were never on hand.
        StockOnHand soh = requireSoh(product.id());
        assertThat(soh.getQuantity())
                .as("both lots must land on hand")
                .isEqualByComparingTo(new BigDecimal("20"));

        List<com.erp.modules.stock.domain.entity.StockMovement> receipts =
                stockMovementRepo.findBySourceDocumentUidAndMovementType(
                        "RCPT-TWOLOT-001", com.erp.modules.stock.domain.enums.MovementType.GOODS_RECEIPT);
        assertThat(receipts).as("one movement row per receipt line").hasSize(2);
        assertThat(receipts.stream()
                .map(com.erp.modules.stock.domain.entity.StockMovement::getSourceEventUid)
                .distinct().count()).isEqualTo(2L);

        // Value ties: 12 × 300 + 8 × 320 = 6160, on hand, in the ledger and in the GL.
        BigDecimal expectedValue = new BigDecimal("6160").setScale(4, RoundingMode.HALF_UP);
        assertThat(soh.getOnHandValue()).isEqualByComparingTo(expectedValue);
        assertThat(inventoryBalance().subtract(inventoryBefore)).isEqualByComparingTo(expectedValue);
    }

    // =========================================================================
    // Persona UAT C2 — the negative-stock block was defeated by ordinary fast selling.
    //
    // The block is decided synchronously at finalise, but the deduction is asynchronous (the outbox
    // poller runs ~1s later). Every sale started inside that window read the same pre-sale quantity,
    // so with 198 on hand and blocking ON, eight consecutive sales of 30 were ALL accepted and
    // on-hand finished at −42, with no refusal and no signal.
    //
    // The fix claims the quantity on stock_on_hand.reserved_qty in the same transaction as the
    // check, behind a row lock, and releases it when the movement finally posts. These tests pin the
    // claim/release lifecycle. The RACE ITSELF IS NOT COVERED BY A TEST — two genuinely concurrent
    // transactions cannot be driven deterministically from this single-threaded harness; what is
    // covered is that the state a second caller would read is written before the first commits.
    // =========================================================================

    @Test
    void secondSaleInsideTheAsyncDeductionWindowIsRefused_notSilentlyOversold() {
        ProductDto product = stockableProduct("RaceWidget");
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-RACE-001", product,
                new BigDecimal("10"), new BigDecimal("500"), 1L));

        setCtx();
        salesSettingsService.update(new UpdateSalesSettingsRequest(
                company.getUid(), false, null, "TZS", false));   // block negative stock

        // Sale 1 of 8 — finalises fine, but its stock event is deliberately NOT dispatched yet.
        // This is exactly the state every till was in during the eight-sale oversell.
        setCtx();
        SalesInvoiceDto first = makeSaleInvoice(product.uid(), new BigDecimal("8"));
        setCtx();
        salesInvoiceService.finalise(first.uid(), new FinaliseInvoiceRequest());

        assertThat(requireSoh(product.id()).getQuantity())
                .as("nothing has been deducted yet — this is the window the race lived in")
                .isEqualByComparingTo(new BigDecimal("10"));

        // Sale 2 of 5. On-hand still reads 10, so a plain availability read would wave it through
        // and leave −3. The claim from sale 1 makes only 2 available, so it must be refused.
        setCtx();
        SalesInvoiceDto second = makeSaleInvoice(product.uid(), new BigDecimal("5"));
        assertThatThrownBy(() -> {
            setCtx();
            salesInvoiceService.finalise(second.uid(), new FinaliseInvoiceRequest());
        })
                .isInstanceOf(com.erp.platform.common.api.ConflictException.class)
                .hasMessageContaining("Not enough stock of RaceWidget")
                .hasMessageContaining("2 available");

        // The refused sale leaves no claim behind — its transaction rolled back whole.
        assertThat(requireSoh(product.id()).getReservedQty())
                .as("a refused sale must not strand a reservation")
                .isEqualByComparingTo(new BigDecimal("8"));

        // Once sale 1 actually issues, the claim lifts and the quantity falls — never both at once.
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED));
        StockOnHand after = requireSoh(product.id());
        assertThat(after.getQuantity()).isEqualByComparingTo(new BigDecimal("2"));
        assertThat(after.getReservedQty()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    // =========================================================================
    // ADR-0028 D-2 FIX — Finding 1: receipt at LOC1 syncs avg to LOC2 as well
    //
    // Scenario:
    //   LOC1 (default): has 10 units @ 400 avg (on_hand_value = 4000)
    //   New receipt: 5 units @ 700 at LOC1
    //   Expected new avg = (4000 + 3500) / 15 = 500.0000
    //   BOTH LOC1 and LOC2 must carry avg_cost = 500.0000 after the receipt.
    //   LOC2 on_hand_value must be re-attributed: LOC2.qty × 500 (not still at 400-avg).
    // =========================================================================

    @Test
    void receipt_atLoc1_syncsAvgCostToLoc2_finding1() {
        ProductDto product = stockableProduct("MultiLoc-P1");

        // Seed LOC2 (a second non-default WAREHOUSE location at the same branch).
        StockLocation loc2 = new StockLocation(
                company.getId(), branch.getId(),
                "LOC2-" + branch.getId(), "Warehouse B",
                LocationType.WAREHOUSE, false, null);
        loc2 = stockLocationRepo.save(loc2);
        final Long loc2Id = loc2.getId();

        // Directly seed an on-hand row at LOC2 simulating a prior receipt there:
        // 10 units @ avg=400, on_hand_value=4000
        StockOnHand loc2Soh = new StockOnHand(company.getId(), branch.getId(), loc2Id, product.id());
        txTemplate.execute(s -> {
            StockOnHand saved = stockOnHandRepo.save(loc2Soh);
            // Simulate existing values via applyCostRecompute (qty not set here — posting service
            // manages qty; we need avg_cost and on_hand_value in place for the avg-sync test).
            saved.applyDelta(new BigDecimal("10"), null);   // qty = 10
            saved.applyCostRecompute(new BigDecimal("400"),
                    new BigDecimal("4000").setScale(4, java.math.RoundingMode.HALF_UP), null);
            stockOnHandRepo.save(saved);
            return null;
        });

        // Now dispatch a NEW receipt of 5 units @ 700 at the branch default LOC1.
        // The valuation service must aggregate both LOC1 (qty=0) and LOC2 (qty=10) to compute avg.
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-MLOC-001", product,
                new BigDecimal("5"), new BigDecimal("700"), 1L));

        // Expected: totalQty = 10 + 5 = 15; totalValue = 4000 + 3500 = 7500; avg = 7500/15 = 500
        BigDecimal expectedAvg = new BigDecimal("7500")
                .divide(new BigDecimal("15"), 4, RoundingMode.HALF_UP);  // 500.0000

        // LOC2 row must have avg_cost synced to the new company-product avg
        StockOnHand loc2After = stockOnHandRepo
                .findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                        company.getId(), branch.getId(), loc2Id, product.id())
                .orElseThrow(() -> new AssertionError("No on-hand row at LOC2 after receipt"));

        assertThat(loc2After.getAvgCost())
                .as("Finding 1: receipt at LOC1 must sync avg_cost to LOC2 row (ADR-0028 D-2)")
                .isEqualByComparingTo(expectedAvg);

        assertThat(loc2After.getOnHandValue())
                .as("Finding 1: LOC2 on_hand_value must be re-attributed (qty × new_avg = 10 × 500 = 5000)")
                .isEqualByComparingTo(new BigDecimal("5000").setScale(4, RoundingMode.HALF_UP));

        // Recon: Σ on_hand_value across all locations must equal 7500
        BigDecimal totalOnHandValue = stockOnHandRepo.findByCompanyIdAndProductId(
                        company.getId(), product.id()).stream()
                .map(StockOnHand::getOnHandValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalOnHandValue)
                .as("Finding 1: Σ on_hand_value across all locations must equal total inventory value")
                .isEqualByComparingTo(new BigDecimal("7500").setScale(4, RoundingMode.HALF_UP));
    }

    // =========================================================================
    // ADR-0028 D-2 FIX — Finding 2: costIssue uses company-product avg, not isolated per-location avg
    //
    // Scenario: company has product at two locations
    //   LOC1: 8 units, avg_cost 300 (set from prior receipt)
    //   LOC2: 4 units, avg_cost 300 (same company-product avg)
    //   Issue 2 units from LOC1 — issued value must be 2 × 300 = 600, not some other avg.
    //   If the bug was present, a freshly created LOC1 row with avg=null would cause COGS skip.
    // =========================================================================

    @Test
    void costIssue_usesCompanyProductAvg_notIsolatedLocationAvg_finding2() {
        ProductDto product = stockableProduct("MultiLoc-P2");

        // Receive 12 units @ 300 at default location (LOC1-equivalent) → avg = 300, value = 3600
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-MLOC2-001", product,
                new BigDecimal("12"), new BigDecimal("300"), 1L));

        StockOnHand sohAfterReceipt = requireSoh(product.id());
        assertThat(sohAfterReceipt.getAvgCost()).isEqualByComparingTo(new BigDecimal("300"));

        // Sell 4 units — costIssue must use company avg = 300; issued value = 4 × 300 = 1200
        SalesInvoiceDto draft = makeSaleInvoice(product.uid(), new BigDecimal("4"));
        salesInvoiceService.finalise(draft.uid(), new FinaliseInvoiceRequest());
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED));

        BigDecimal expectedIssuedValue = new BigDecimal("1200.0000");

        // on_hand_value: 3600 − 1200 = 2400
        assertThat(requireSoh(product.id()).getOnHandValue())
                .as("Finding 2: on_hand_value must use company-product avg for COGS deduction")
                .isEqualByComparingTo(new BigDecimal("2400").setScale(4, RoundingMode.HALF_UP));

        // COGS GL: DR 1200
        assertThat(cogsBalance())
                .as("Finding 2: COGS must equal qty × company-product avg_cost = 4 × 300 = 1200")
                .isEqualByComparingTo(expectedIssuedValue);

        // Recon: on_hand_value must still equal inventory GL balance (invariant holds post-issue)
        assertThat(inventoryBalance())
                .as("Finding 2: Inventory GL balance must equal on_hand_value after issue")
                .isEqualByComparingTo(requireSoh(product.id()).getOnHandValue());
    }

    // =========================================================================
    // ADR-0028 D-2 FIX — Finding (post-review verify): costIssue + reverseIssue must target the
    // branch DEFAULT location row, not use the deprecated single-(company,branch,product) finder.
    //
    // Once a second location row exists for the product in the branch (e.g. an in-branch transfer
    // to a non-default location), the deprecated Optional finder matches 2 rows and throws
    // NonUniqueResultException — poisoning the SALE.FINALISED / SALE.VOIDED handler so the COGS
    // leg and its reversal never complete. This test reproduces that by seeding a second location
    // row, then drives the full finalise → void flow which exercises costIssue then reverseIssue.
    // =========================================================================

    @Test
    void costIssueAndReverseIssue_targetDefaultLocation_withSecondLocationRowPresent() {
        ProductDto product = stockableProduct("MultiLoc-IssueVoid");

        // Receipt 10 @ 500 at the branch default location → avg = 500, value = 5000 (default row).
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-MLOC-IV-001", product,
                new BigDecimal("10"), new BigDecimal("500"), 1L));

        // Seed a SECOND non-default location row for the SAME product in the SAME branch (the state
        // an in-branch transfer would create). 4 units @ avg 500, value 2000 — keeps the company-
        // product avg at 500 (Σvalue 7000 / Σqty 14 = 500).
        StockLocation loc2 = stockLocationRepo.save(new StockLocation(
                company.getId(), branch.getId(),
                "LOC2-IV-" + branch.getId(), "Warehouse B (IV)",
                LocationType.WAREHOUSE, false, null));
        final Long loc2Id = loc2.getId();
        txTemplate.execute(s -> {
            StockOnHand row = stockOnHandRepo.save(
                    new StockOnHand(company.getId(), branch.getId(), loc2Id, product.id()));
            row.applyDelta(new BigDecimal("4"), null);
            row.applyCostRecompute(new BigDecimal("500"),
                    new BigDecimal("2000").setScale(4, RoundingMode.HALF_UP), null);
            stockOnHandRepo.save(row);
            return null;
        });

        // Default-location row value before the sale (for the post-void restoration assertion).
        BigDecimal defaultValueBefore = stockOnHandRepo
                .findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                        company.getId(), branch.getId(),
                        locationResolver.defaultLocationId(company.getId(), branch.getId()),
                        product.id())
                .orElseThrow().getOnHandValue();   // 5000

        // Sell 4 → SALE.FINALISED dispatch runs costIssue. PRE-FIX this throws
        // NonUniqueResultException (two location rows) and the handler TX rolls back.
        SalesInvoiceDto draft = makeSaleInvoice(product.uid(), new BigDecimal("4"));
        salesInvoiceService.finalise(draft.uid(), new FinaliseInvoiceRequest());
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED));

        // COGS = 4 × company avg 500 = 2000; default-location value drops 5000 → 3000.
        assertThat(cogsBalance())
                .as("costIssue must cost at the company-product avg (4 × 500) even with a second location row")
                .isEqualByComparingTo(new BigDecimal("2000.0000"));
        Long defaultLocId = locationResolver.defaultLocationId(company.getId(), branch.getId());
        assertThat(stockOnHandRepo
                .findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                        company.getId(), branch.getId(), defaultLocId, product.id())
                .orElseThrow().getOnHandValue())
                .as("costIssue must decrement the DEFAULT location row (where the qty leg landed)")
                .isEqualByComparingTo(new BigDecimal("3000").setScale(4, RoundingMode.HALF_UP));

        // Void → SALE.VOIDED dispatch runs reverseIssue. PRE-FIX this also throws.
        salesInvoiceService.voidInvoice(draft.uid(), new VoidInvoiceRequest("multi-loc void"));
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_VOIDED));

        // reverseIssue restores the default-location row's value to its pre-sale figure (5000),
        // avg untouched (D-5), and COGS nets back to zero.
        assertThat(stockOnHandRepo
                .findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                        company.getId(), branch.getId(), defaultLocId, product.id())
                .orElseThrow().getOnHandValue())
                .as("reverseIssue must restore the DEFAULT location row to its pre-sale value")
                .isEqualByComparingTo(defaultValueBefore);
        assertThat(cogsBalance())
                .as("COGS must net to zero after void (issue DR cancelled by reversal CR)")
                .isEqualByComparingTo(BigDecimal.ZERO);

        // Recon: Σ on_hand_value across BOTH locations must equal the inventory GL balance PLUS the
        // directly-seeded loc2 value (2000), which was injected via applyCostRecompute in this test
        // and so never posted to the GL — the receipt (5000) is the only GL-backed movement, and
        // issue+void net to zero. Σ = 5000 (default) + 2000 (seeded loc2) = 7000; GL 1300 = 5000.
        BigDecimal seededLoc2Value = new BigDecimal("2000").setScale(4, RoundingMode.HALF_UP);
        BigDecimal totalOnHandValue = stockOnHandRepo
                .findByCompanyIdAndProductId(company.getId(), product.id()).stream()
                .map(StockOnHand::getOnHandValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalOnHandValue)
                .as("Σ on_hand_value = GL-backed inventory balance + the directly-seeded loc2 value")
                .isEqualByComparingTo(inventoryBalance().add(seededLoc2Value));
    }

    // =========================================================================
    // ADR-0028 D-2 FIX — Finding (post-review verify): applyLandedCost must capitalise into the
    // company-product moving average across ALL location rows (mirrors doRecomputeOnReceipt), not
    // a single branch row via the deprecated finder (which both diverges the per-location avg and
    // throws NonUniqueResultException once 2+ location rows exist for the product in the branch).
    // =========================================================================

    @Test
    void applyLandedCost_capitalisesAcrossAllLocationRows_keepsAvgSynced() {
        ProductDto product = stockableProduct("MultiLoc-Landed");

        // Receipt 10 @ 500 at the branch default location → avg = 500, value = 5000 (default row).
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-MLOC-LC-001", product,
                new BigDecimal("10"), new BigDecimal("500"), 1L));

        // Seed a SECOND location row: 5 units @ avg 500, value 2500. Σqty 15, Σvalue 7500, avg 500.
        StockLocation loc2 = stockLocationRepo.save(new StockLocation(
                company.getId(), branch.getId(),
                "LOC2-LC-" + branch.getId(), "Warehouse B (LC)",
                LocationType.WAREHOUSE, false, null));
        final Long loc2Id = loc2.getId();
        txTemplate.execute(s -> {
            StockOnHand row = stockOnHandRepo.save(
                    new StockOnHand(company.getId(), branch.getId(), loc2Id, product.id()));
            row.applyDelta(new BigDecimal("5"), null);
            row.applyCostRecompute(new BigDecimal("500"),
                    new BigDecimal("2500").setScale(4, RoundingMode.HALF_UP), null);
            stockOnHandRepo.save(row);
            return null;
        });

        // Apply landed cost of 1500 across the company-product. New avg = (7500 + 1500) / 15 = 600.
        // applyLandedCost is @Transactional(MANDATORY) → wrap in a tx. PRE-FIX this throws
        // NonUniqueResultException (two location rows match the deprecated finder).
        txTemplate.executeWithoutResult(s ->
                inventoryValuationService.applyLandedCost(
                        company.getId(), branch.getId(), product.id(), new BigDecimal("1500")));

        BigDecimal expectedAvg = new BigDecimal("600").setScale(4, RoundingMode.HALF_UP);
        Long defaultLocId = locationResolver.defaultLocationId(company.getId(), branch.getId());

        StockOnHand defaultRow = stockOnHandRepo
                .findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                        company.getId(), branch.getId(), defaultLocId, product.id())
                .orElseThrow();
        StockOnHand loc2Row = stockOnHandRepo
                .findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                        company.getId(), branch.getId(), loc2Id, product.id())
                .orElseThrow();

        // BOTH rows carry the new synced company-product avg.
        assertThat(defaultRow.getAvgCost())
                .as("landed cost must sync the new avg to the default-location row")
                .isEqualByComparingTo(expectedAvg);
        assertThat(loc2Row.getAvgCost())
                .as("landed cost must sync the new avg to the SECOND location row (D-2)")
                .isEqualByComparingTo(expectedAvg);

        // on_hand_value re-attributed: default 10 × 600 = 6000, loc2 5 × 600 = 3000.
        assertThat(defaultRow.getOnHandValue())
                .isEqualByComparingTo(new BigDecimal("6000").setScale(4, RoundingMode.HALF_UP));
        assertThat(loc2Row.getOnHandValue())
                .isEqualByComparingTo(new BigDecimal("3000").setScale(4, RoundingMode.HALF_UP));

        // Recon: Σ on_hand_value = 9000 = prior 7500 + 1500 landed cost.
        BigDecimal totalOnHandValue = stockOnHandRepo
                .findByCompanyIdAndProductId(company.getId(), product.id()).stream()
                .map(StockOnHand::getOnHandValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalOnHandValue)
                .as("Σ on_hand_value must rise by exactly the allocated landed cost (7500 + 1500 = 9000)")
                .isEqualByComparingTo(new BigDecimal("9000").setScale(4, RoundingMode.HALF_UP));
    }

    // =========================================================================
    // Private helpers
    // =========================================================================

    private void setCtx() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "invval_root", true, company.getId(), branch.getId(), null));
    }

    private ProductDto stockableProduct(String name) {
        setCtx();
        ProductDto p = productService.create(new CreateProductRequest(
                company.getUid(), null, name, null,
                ProductType.GOODS, true, true, pcsUid, null, VatStatus.STANDARD, null, null, null, null, null, null, null, null, null));
        productService.setPrice(p.uid(),
                new SetProductPriceRequest(priceListUid, new MoneyDto("1000", "TZS")));
        return p;
    }

    /** The three uids a genuinely matchable goods bill line has to carry. */
    private record PurchaseChain(String poUid, String poLineUid, String grLineUid) {}

    /**
     * Order and receive {@code qty} of {@code product} at {@code unitCost} through the REAL purchase
     * path, dispatch the receipt's own STOCK.RECEIVED, and hand back the uids a bill line needs.
     *
     * <p>These three bill-match tests used to fabricate a GR line uid ("GR-LINE-FAKE-001") with no
     * purchase order behind it. That stopped working — correctly — when commit 6a8aa0a5 made
     * {@code BillMatchServiceImpl.evaluate} FAIL CLOSED: a line that claims a purchase link whose
     * order/receipt line cannot be resolved is now HELD rather than stamped MATCHED, because the
     * control did not run. (Live UAT had a 15 × 9,999,999 bill sail through against a 20 × 4,500
     * order line, both facts null, both variances zero, and auto-post to the GL.) A held bill never
     * reaches {@code postMatchedBillToGl}, so nothing was posted and GRNI kept the receipt's credit
     * with no offsetting debit — which is exactly what the failures showed (-10 000, not a wrong
     * figure). The product is right; the fixture was describing a state the product cannot produce
     * anyway — {@code DirectGoodsReceiptServiceImpl} synthesises a backing PO precisely so that
     * every goods_receipt_line hangs off a purchase_order_line.
     *
     * <p>Bill unit cost must equal the PO unit cost and billed qty must equal received qty at the
     * call sites, so both variances are zero and the clean-match path (not accept-variance) is what
     * gets exercised.
     */
    private PurchaseChain purchaseAndReceive(ProductDto product, BigDecimal qty, BigDecimal unitCost) {
        setCtx();
        PurchaseOrderDto draft = poService.create(new CreatePurchaseOrderRequest(
                company.getUid(), supplierUid, "TZS", null, null,
                List.of(new AddPurchaseOrderLineRequest(product.uid(), pcsUid, qty, unitCost, null))));
        PurchaseOrderDto placed = poService.placeOrder(draft.uid());
        String poLineUid = placed.lines().get(0).uid();

        GoodsReceiptDto gr = grService.createAndReceive(new CreateGoodsReceiptRequest(
                placed.uid(), "InvVal IT receipt",
                List.of(new GoodsReceiptLineRequest(poLineUid, qty))));

        // createAndReceive raises its OWN STOCK.RECEIVED. Drive that one and only that one — a
        // synthetic receipt event on top would credit GRNI twice and the netting assertions would
        // fail for a real reason.
        dispatcher.dispatchOne(pendingEvent(DomainEventType.STOCK_RECEIVED));

        return new PurchaseChain(placed.uid(), poLineUid, gr.lines().get(0).uid());
    }

    /** Publishes a STOCK.RECEIVED event inside its own TX and returns the new event's id. */
    private Long publishReceiptEvent(String receiptUid, ProductDto product,
                                      BigDecimal qty, BigDecimal cost, Long aggId) {
        StockReceivedPayload payload = new StockReceivedPayload(
                receiptUid, company.getId(), branch.getId(), Instant.now(),
                List.of(new StockReceivedPayload.LineItem(
                        product.id(), product.uid(), null, qty, cost)));
        txTemplate.execute(s -> {
            outboxPublisher.publish(DomainEventType.STOCK_RECEIVED,
                    DomainEventType.AGG_GOODS_RECEIPT, aggId, receiptUid,
                    company.getId(), branch.getId(), payload);
            return null;
        });
        return pendingEvent(DomainEventType.STOCK_RECEIVED);
    }

    private SalesInvoiceDto makeSaleInvoice(String productUid, BigDecimal qty) {
        setCtx();
        SalesInvoiceDto draft = salesInvoiceService.create(new CreateSalesInvoiceRequest(
                company.getUid(), customerUid, agentUid, "TZS", null, null));
        salesInvoiceService.addLine(draft.uid(),
                new AddInvoiceLineRequest(productUid, pcsUid, qty, null, null));
        return draft;
    }

    /** Returns the latest PENDING domain event of the given type. */
    private Long pendingEvent(String eventType) {
        return domainEventRepo.findAll().stream()
                .filter(e -> eventType.equals(e.getEventType()))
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

    /** Net balance for a GL account: SUM(debit) − SUM(credit). Returns ZERO when null. */
    private BigDecimal safeBalance(Long accountId) {
        BigDecimal b = journalLines.accountBalance(company.getId(), accountId);
        return b != null ? b : BigDecimal.ZERO;
    }

    // Account ID helpers — use GlConfigRepository directly (no MANDATORY TX needed)
    private BigDecimal inventoryBalance() {
        return safeBalance(glConfigRepo
                .findByCompanyIdAndConfigKey(company.getId(), GlConfigKey.INVENTORY)
                .orElseThrow().getAccountId());
    }

    private BigDecimal grniBalance() {
        return safeBalance(glConfigRepo
                .findByCompanyIdAndConfigKey(company.getId(), GlConfigKey.GRNI)
                .orElseThrow().getAccountId());
    }

    private BigDecimal cogsBalance() {
        return safeBalance(glConfigRepo
                .findByCompanyIdAndConfigKey(company.getId(), GlConfigKey.COGS)
                .orElseThrow().getAccountId());
    }

    private BigDecimal apBalance() {
        return safeBalance(glConfigRepo
                .findByCompanyIdAndConfigKey(company.getId(), GlConfigKey.ACCOUNTS_PAYABLE)
                .orElseThrow().getAccountId());
    }

    private BigDecimal purchasesBalance() {
        return safeBalance(glConfigRepo
                .findByCompanyIdAndConfigKey(company.getId(), GlConfigKey.PURCHASES)
                .orElseThrow().getAccountId());
    }

    private BigDecimal obeBalance() {
        return safeBalance(glConfigRepo
                .findByCompanyIdAndConfigKey(company.getId(), GlConfigKey.OPENING_BALANCE_EQUITY)
                .orElseThrow().getAccountId());
    }

    private BigDecimal stockAdjBalance() {
        return safeBalance(glConfigRepo
                .findByCompanyIdAndConfigKey(company.getId(), GlConfigKey.STOCK_ADJUSTMENT)
                .orElseThrow().getAccountId());
    }

    // =========================================================================
    // G-11 re-post: an invoice with one costed and one uncosted line
    //
    // The costed line books the invoice's COGS journal (source ref = invoice uid). Re-posting the
    // uncosted line's exception used to go through that same by-source idempotency guard, find the
    // invoice's existing COGS journal and post nothing - the cost of sales stayed understated. The
    // catch-up is now its own journal (source ref invoice uid + ":UNC:" + product id).
    // =========================================================================

    /** Σ on_hand_value over the company's products. */
    private BigDecimal totalOnHandValue() {
        return stockOnHandRepo.findAll().stream()
                .filter(r -> company.getId().equals(r.getCompanyId()))
                .map(StockOnHand::getOnHandValue)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private java.util.List<com.erp.modules.gl.domain.entity.JournalEntry> cogsJournals(String ref) {
        return journalEntryRepo.findAll().stream()
                .filter(e -> e.getSourceType() == com.erp.modules.gl.domain.enums.JournalSourceType.COGS
                        && ref.equals(e.getSourceRef()))
                .toList();
    }

    private SalesInvoiceDto mixedInvoiceAndDispatch(ProductDto costed, ProductDto uncosted) {
        setCtx();
        salesSettingsService.update(new UpdateSalesSettingsRequest(
                company.getUid(), false, null, "TZS", true));
        setCtx();
        SalesInvoiceDto draft = makeSaleInvoice(costed.uid(), new BigDecimal("2"));
        setCtx();
        salesInvoiceService.addLine(draft.uid(),
                new AddInvoiceLineRequest(uncosted.uid(), pcsUid, new BigDecimal("3"), null, null));
        setCtx();
        salesInvoiceService.finalise(draft.uid(), new FinaliseInvoiceRequest());
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED));
        return draft;
    }

    private com.erp.modules.gl.domain.dto.GlPostingExceptionDto openCogsException(String invoiceUid) {
        setCtx();
        return postingExceptions.list(company.getId(), null, null, null, false,
                        org.springframework.data.domain.PageRequest.of(0, 50)).getContent().stream()
                .filter(e -> invoiceUid.equals(e.sourceRef()) && "UNCOSTED_ISSUE".equals(e.kind()))
                .findFirst().orElseThrow(() -> new AssertionError("no open SALE_COGS exception"));
    }

    @Test
    void uncostedLineRepost_booksASecondCogsJournal_stockAndGlAgree_andIsIdempotent() {
        ProductDto costed = stockableProduct("MixCosted");
        ProductDto uncosted = stockableProduct("MixUncosted");
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-MIX-A", costed,
                new BigDecimal("20"), new BigDecimal("600"), 1L));

        SalesInvoiceDto invoice = mixedInvoiceAndDispatch(costed, uncosted);

        assertThat(cogsJournals(invoice.uid())).as("COGS for the costed line only").hasSize(1);
        var exception = openCogsException(invoice.uid());

        // The cost arrives: a receipt of the uncosted product (on-hand -3 -> 7 at avg 500).
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-MIX-B", uncosted,
                new BigDecimal("10"), new BigDecimal("500"), 2L));
        BigDecimal avg = requireSoh(uncosted.id()).getAvgCost();
        BigDecimal catchUp = new BigDecimal("3").multiply(avg)
                .setScale(4, java.math.RoundingMode.HALF_UP);

        setCtx();
        postingExceptions.repost(company.getId(), exception.uid(), null);

        // (1) the invoice's own COGS journal is untouched; the catch-up is a separate journal
        assertThat(cogsJournals(invoice.uid())).hasSize(1);
        var catchUps = cogsJournals(InventoryGlPoster.uncostedCatchUpRef(invoice.uid(), uncosted.id()));
        assertThat(catchUps).as("one catch-up journal for the uncosted product").hasSize(1);
        assertThat(catchUps.get(0).getTotalDebit()).isEqualByComparingTo(catchUp);

        // (2) stock value (qty x avg) and the GL inventory account tell the same story
        assertThat(totalOnHandValue()).isEqualByComparingTo(inventoryBalance());
        assertThat(requireSoh(uncosted.id()).getOnHandValue())
                .isEqualByComparingTo(new BigDecimal("7").multiply(avg));

        // (3) a second re-post does nothing more
        BigDecimal valueAfter = totalOnHandValue();
        BigDecimal glAfter = inventoryBalance();
        setCtx();
        assertThatThrownBy(() -> postingExceptions.repost(company.getId(), exception.uid(), null))
                .isInstanceOf(com.erp.platform.common.api.ConflictException.class);
        assertThat(cogsJournals(InventoryGlPoster.uncostedCatchUpRef(invoice.uid(), uncosted.id())))
                .hasSize(1);
        assertThat(totalOnHandValue()).isEqualByComparingTo(valueAfter);
        assertThat(inventoryBalance()).isEqualByComparingTo(glAfter);
    }

    @Test
    void uncostedExceptionRepostedAfterTheSaleWasVoided_isNotNeeded_andBooksNothing() {
        ProductDto costed = stockableProduct("MixVoidedCosted");
        ProductDto uncosted = stockableProduct("MixVoidedUncosted");
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-NV-A", costed,
                new BigDecimal("20"), new BigDecimal("600"), 1L));
        SalesInvoiceDto invoice = mixedInvoiceAndDispatch(costed, uncosted);
        var exception = openCogsException(invoice.uid());

        setCtx();
        salesInvoiceService.voidInvoice(invoice.uid(), new VoidInvoiceRequest("test void"));
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_VOIDED));
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-NV-B", uncosted,
                new BigDecimal("10"), new BigDecimal("500"), 2L));
        BigDecimal cogsBefore = cogsBalance();
        long journalsBefore = journalEntryRepo.count();

        setCtx();
        var result = postingExceptions.repost(company.getId(), exception.uid(), null);

        assertThat(result.outcome()).isEqualTo("NOT_NEEDED");
        assertThat(journalEntryRepo.count()).isEqualTo(journalsBefore);
        assertThat(cogsBalance()).isEqualByComparingTo(cogsBefore);
        assertThat(cogsJournals(InventoryGlPoster.uncostedCatchUpRef(invoice.uid(), uncosted.id())))
                .isEmpty();
        setCtx();
        var closed = postingExceptions.list(company.getId(), null, null, null, true,
                        org.springframework.data.domain.PageRequest.of(0, 50)).getContent().stream()
                .filter(e -> exception.uid().equals(e.uid())).findFirst().orElseThrow();
        assertThat(closed.status()).isEqualTo("RESOLVED");
        assertThat(closed.outcome()).isEqualTo("NOT_NEEDED");
    }

    @Test
    void voidAfterUncostedRepost_reversesTheCatchUpToo() {
        ProductDto costed = stockableProduct("MixVoidCosted");
        ProductDto uncosted = stockableProduct("MixVoidUncosted");
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-MV-A", costed,
                new BigDecimal("20"), new BigDecimal("600"), 1L));
        SalesInvoiceDto invoice = mixedInvoiceAndDispatch(costed, uncosted);
        var exception = openCogsException(invoice.uid());
        dispatcher.dispatchOne(publishReceiptEvent("RCPT-MV-B", uncosted,
                new BigDecimal("10"), new BigDecimal("500"), 2L));
        setCtx();
        postingExceptions.repost(company.getId(), exception.uid(), null);
        BigDecimal cogsAfterRepost = cogsBalance();
        assertThat(cogsAfterRepost).isEqualByComparingTo(new BigDecimal("2700"));   // 2x600 + 3x500

        setCtx();
        salesInvoiceService.voidInvoice(invoice.uid(), new VoidInvoiceRequest("test void"));
        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_VOIDED));

        assertThat(cogsBalance()).as("all cost of sales, catch-up included, is reversed")
                .isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(totalOnHandValue()).as("stock value comes back with the units")
                .isEqualByComparingTo(inventoryBalance());
        assertThat(requireSoh(uncosted.id()).getOnHandValue())
                .isEqualByComparingTo(new BigDecimal("10").multiply(new BigDecimal("500")));
    }
}
