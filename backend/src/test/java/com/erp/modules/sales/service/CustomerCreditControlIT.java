package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.ap.service.ApGlSeeder;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.iam.domain.dto.GrantRoleRequest;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.domain.entity.Permission;
import com.erp.modules.iam.domain.entity.Role;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.iam.repository.PermissionRepository;
import com.erp.modules.iam.repository.RoleRepository;
import com.erp.modules.iam.service.UserRoleService;
import com.erp.modules.parties.domain.dto.CreateAgentRequest;
import com.erp.modules.parties.domain.dto.CreateCustomerRequest;
import com.erp.modules.parties.domain.dto.CustomerDto;
import com.erp.modules.parties.domain.dto.UpdateCustomerCreditRequest;
import com.erp.modules.parties.domain.dto.UpdateCustomerRequest;
import com.erp.modules.parties.domain.entity.Customer;
import com.erp.modules.parties.domain.enums.AgentKind;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.parties.service.AgentService;
import com.erp.modules.parties.service.CustomerImportHandler;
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
import com.erp.modules.sales.domain.dto.AddInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.AddPaymentRequest;
import com.erp.modules.sales.domain.dto.AddSalesOrderLineRequest;
import com.erp.modules.sales.domain.dto.CancelSalesOrderRequest;
import com.erp.modules.sales.domain.dto.CreateDeliveryRequest;
import com.erp.modules.sales.domain.dto.CreateSalesInvoiceRequest;
import com.erp.modules.sales.domain.dto.CreateSalesOrderRequest;
import com.erp.modules.sales.domain.dto.DeliveryDto;
import com.erp.modules.sales.domain.dto.FinaliseInvoiceRequest;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.SalesOrderDto;
import com.erp.modules.sales.domain.enums.InvoiceStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.domain.exception.CreditLimitException;
import com.erp.modules.stock.domain.dto.StockReceivedPayload;
import com.erp.modules.stock.service.InventoryGlSeeder;
import com.erp.platform.bulk.ImportContext;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportRow;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.money.Money;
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
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/** ADR-0084 C-3 and C-4: who may give credit, the credit hold, and what counts against a limit. */
class CustomerCreditControlIT extends PostgresIntegrationTest {

    @Autowired private OrganisationRepository  organisations;
    @Autowired private CompanyRepository       companies;
    @Autowired private BranchRepository        branches;
    @Autowired private AppUserRepository       users;
    @Autowired private PasswordEncoder         passwordEncoder;
    @Autowired private IamTestData             testData;

    @Autowired private ChartOfAccountService   chartOfAccountService;
    @Autowired private FiscalCalendarService   fiscalCalendarService;
    @Autowired private GlConfigService         glConfigService;
    @Autowired private ApGlSeeder              apGlSeeder;
    @Autowired private InventoryGlSeeder       invGlSeeder;

    @Autowired private ProductService          productService;
    @Autowired private PriceListService        priceListService;
    @Autowired private UnitOfMeasureService    unitService;
    @Autowired private CustomerService         customerService;
    @Autowired private AgentService            agentService;
    @Autowired private TaxRateSeeder           taxRateSeeder;

    @Autowired private SalesOrderService       salesOrderService;
    @Autowired private DeliveryService         deliveryService;
    @Autowired private SalesInvoiceService     salesInvoiceService;

    @Autowired private DomainEventRepository   domainEventRepo;
    @Autowired private DomainEventDispatcher   dispatcher;
    @Autowired private OutboxPublisher         outboxPublisher;
    @Autowired private TransactionTemplate     txTemplate;
    @Autowired private JdbcTemplate            jdbc;

    @Autowired private CustomerRepository      customers;
    @Autowired private CustomerImportHandler   importHandler;
    @Autowired private CreditExposureCalculator exposure;
    @Autowired private CompanyCalendar calendar;
    @Autowired private PermissionRepository    permissions;
    @Autowired private RoleRepository          roles;
    @Autowired private UserRoleService         userRoleService;
    @Autowired private PermissionResolver      permissionResolver;

    private Company  company;
    private Branch   branch;
    private Long     rootId;
    private Customer customer;
    private ProductDto soap;
    private String   pcsUid;
    private String   priceListUid;
    private String   customerUid;
    private String   agentUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();

        Organisation org = organisations.save(new Organisation("Credit IT Org"));
        company = companies.save(new Company(org, "CCIT", "Credit IT Co"));
        branch  = branches.save(new Branch(company, "CCIT1", "Credit IT Branch"));

        AppUser root = new AppUser("cc_root", passwordEncoder.encode("D3lRoot!Xx"), "Del Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root   = users.save(root);
        rootId = root.getId();

        setCtx();

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        apGlSeeder.seedDefaults(company.getId());
        invGlSeeder.seedDefaults(company.getId());
        taxRateSeeder.seedDefaults(company.getId());

        pcsUid = unitService.create(
                new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces")).uid();
        priceListUid = priceListService.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();

        customerUid = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Credit IT Customer",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT, null, null, null)).uid();

        agentUid = agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "Credit IT Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.EXTERNAL, null)).uid();
        customer = customers.findByCompanyIdAndUid(company.getId(), customerUid).orElseThrow();
        soap = stockableProduct("Soap", "1000");
        publishAndDispatchReceipt(soap, new BigDecimal("50"), new BigDecimal("400"));
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    // --- C-4: one shilling, one place, at every stage ---

    @Test
    void exposure_countsEachStageOnce_andNeverTheDocumentBeingChecked() {
        SalesOrderDto so = salesOrderService.create(new CreateSalesOrderRequest(
                company.getUid(), customerUid, agentUid, "TZS", LocalDate.now(), null, null, null, null));
        salesOrderService.addLine(so.uid(), new AddSalesOrderLineRequest(
                soap.uid(), pcsUid, new BigDecimal("4"), null, null, null));
        assertThat(exposure(null, null)).as("a draft order is no promise").isEqualByComparingTo("0");

        salesOrderService.confirm(so.uid());
        assertThat(exposure(null, null)).as("ordered").isEqualByComparingTo("4720");
        assertThat(exposure(so.id(), null)).as("the order itself").isEqualByComparingTo("0");

        DeliveryDto delivery = deliveryService.create(new CreateDeliveryRequest(so.uid(),
                LocalDate.now(), null, List.of(new CreateDeliveryRequest.DeliveryLineRequest(
                        salesOrderService.listLines(so.uid()).get(0).uid(), new BigDecimal("1")))));
        assertThat(exposure(null, null)).as("part delivered").isEqualByComparingTo("4720");

        SalesInvoiceDto draft = deliveryService.createInvoiceFromDelivery(delivery.uid());
        assertThat(exposure(null, null)).as("draft invoice").isEqualByComparingTo("4720");
        assertThat(exposure(null, draft.id())).as("all but the draft").isEqualByComparingTo("3540");

        salesInvoiceService.finalise(draft.uid(), new FinaliseInvoiceRequest());
        assertThat(exposure(null, null)).as("finalised, not in receivables")
                .isEqualByComparingTo("4720");

        dispatcher.dispatchOne(pendingEvent(DomainEventType.SALE_FINALISED));
        setCtx();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ar_invoices WHERE company_id = ?",
                Long.class, company.getId())).isEqualTo(1L);
        assertThat(exposure(null, null)).as("in receivables").isEqualByComparingTo("4720");

        salesOrderService.cancel(so.uid(), new CancelSalesOrderRequest("changed mind"));
        assertThat(exposure(null, null)).as("rest of the order cancelled").isEqualByComparingTo("1180");
    }

    @Test
    void draftInvoice_countsOnlyItsUnpaidPart_andUsesUpTheLimit() {
        SalesInvoiceDto first = invoice("2");
        salesInvoiceService.addPayment(first.uid(),
                new AddPaymentRequest(TenderType.CASH, new BigDecimal("360"), "TZS", null));
        assertThat(exposure(null, null)).isEqualByComparingTo("2000");

        customerService.updateCreditByUid(customerUid, credit("3000", false, null));
        SalesInvoiceDto second = invoice("1");
        asUserWith("CC_SELLER", "SALES.INVOICE.CREATE");
        assertThatThrownBy(() -> salesInvoiceService.finalise(second.uid(), new FinaliseInvoiceRequest()))
                .isInstanceOf(CreditLimitException.class)
                .hasMessageContaining("open orders and invoices");
    }

    // --- C-3: hold when an unpaid part is finalised ---

    @Test
    void hold_stopsAnUnpaidInvoice_withoutTheOverride() {
        customerService.updateCreditByUid(customerUid, credit(null, true, "Cheque bounced"));
        SalesInvoiceDto unpaid = invoice("1");
        SalesInvoiceDto paid = invoice("1");
        salesInvoiceService.addPayment(paid.uid(),
                new AddPaymentRequest(TenderType.CASH, new BigDecimal("1180"), "TZS", null));

        AppUser manager = asUserWith("CC_MANAGER", "SALES.CREDIT.OVERRIDE");
        asUserWith("CC_CLERK", "SALES.INVOICE.CREATE");
        assertThatThrownBy(() -> salesInvoiceService.finalise(unpaid.uid(), new FinaliseInvoiceRequest()))
                .isInstanceOf(CreditLimitException.class)
                .hasMessageContaining("on hold").hasMessageContaining("Cheque bounced");
        assertThat(finalise(paid, null))
                .as("paid in full").isEqualTo(InvoiceStatus.FINALISED);

        assertThat(finalise(unpaid, manager.getUid()))
                .as("a manager approved it").isEqualTo(InvoiceStatus.FINALISED);
        assertThat(auditRows("SALES.CREDIT.OVERRIDE")).isEqualTo(1L);
    }

    @Test
    void hold_goesThroughForSomeoneWithTheOverride_andLiftsWhenReleased() {
        customerService.updateCreditByUid(customerUid, credit(null, true, "Cheque bounced"));
        SalesInvoiceDto first = invoice("1");
        SalesInvoiceDto second = invoice("1");
        asUserWith("CC_BOSS", "SALES.INVOICE.CREATE", "SALES.CREDIT.OVERRIDE");
        assertThat(finalise(first, null))
                .isEqualTo(InvoiceStatus.FINALISED);

        setCtx();
        customerService.updateCreditByUid(customerUid, credit(null, false, null));
        asUserWith("CC_CLERK2", "SALES.INVOICE.CREATE");
        assertThat(finalise(second, null))
                .isEqualTo(InvoiceStatus.FINALISED);
    }

    // --- C-3: who may set the limit ---

    @Test
    void limit_needsTheCreditPermission_onCreateUpdateAndImport_butUnchangedIsFine() {
        customerService.updateCreditByUid(customerUid, credit("5000", false, null));
        asUserWith("CC_FRONT", "CUSTOMER.MANAGE", "CUSTOMER.IMPORT");

        assertThatThrownBy(() -> customerService.create(create("New Co", limit("100"))))
                .isInstanceOf(ForbiddenException.class).hasMessageContaining("credit limit");
        assertThat(customerService.create(create("Cash Co", null)).creditLimit()).isNull();

        assertThatThrownBy(() -> customerService.updateByUid(customerUid,
                update(limit("5001")))).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> customerService.updateByUid(customerUid, update(null)))
                .as("clearing it is a change too").isInstanceOf(ForbiddenException.class);
        assertThat(customerService.updateByUid(customerUid, update(limit("5000.00")))
                .displayName()).isEqualTo("Renamed");

        assertThatThrownBy(() -> importLimit("9000")).isInstanceOf(ForbiddenException.class);
        importLimit("5000");

        asUserWith("CC_CREDIT", "CUSTOMER.MANAGE", "CUSTOMER.CREDIT.MANAGE");
        importLimit("9000");
        assertThat(new BigDecimal(customerService.getByUid(customerUid).creditLimit().amount()))
                .isEqualByComparingTo("9000");
    }

    @Test
    void creditChange_recordsOldAndNew_andAHoldNeedsAReason() {
        customerService.updateCreditByUid(customerUid, credit("5000", false, null));
        assertThatThrownBy(() -> customerService.updateCreditByUid(customerUid, credit("5000", true, " ")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("why");

        CustomerDto held = customerService.updateCreditByUid(customerUid,
                credit("7000", true, "Late payer"));
        assertThat(held.onHold()).isTrue();
        assertThat(held.holdReason()).isEqualTo("Late payer");

        String detail = jdbc.queryForObject("SELECT detail::text FROM audit_logs "
                + "WHERE action = 'CUSTOMER.CREDIT.UPDATE' ORDER BY id DESC LIMIT 1", String.class);
        assertThat(detail).contains("5000", "7000", "Late payer");
    }

    // -----------------------------------------------------------------------

    /** What the calculator says is outstanding, leaving out the given document. */
    private BigDecimal exposure(Long orderId, Long invoiceId) {
        return exposure.assess(company.getId(), customer.getId(), null, "TZS",
                new Money(new BigDecimal("1000000"), "TZS"), calendar.today(company.getId()),
                orderId, invoiceId).exposure();
    }

    private SalesInvoiceDto invoice(String qty) {
        SalesInvoiceDto draft = salesInvoiceService.create(new CreateSalesInvoiceRequest(
                company.getUid(), customerUid, agentUid, "TZS", null, null));
        salesInvoiceService.addLine(draft.uid(),
                new AddInvoiceLineRequest(soap.uid(), pcsUid, new BigDecimal(qty), null, null));
        return draft;
    }

    private static UpdateCustomerCreditRequest credit(String limit, boolean hold, String reason) {
        return new UpdateCustomerCreditRequest(limit == null ? null : new BigDecimal(limit),
                limit == null ? null : "TZS", hold, reason);
    }

    private CreateCustomerRequest create(String name, com.erp.modules.parties.domain.dto.MoneyDto limit) {
        return new CreateCustomerRequest(company.getId(), PartyType.INDIVIDUAL, name,
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT, limit, null, null);
    }

    private static UpdateCustomerRequest update(com.erp.modules.parties.domain.dto.MoneyDto limit) {
        return new UpdateCustomerRequest(PartyType.INDIVIDUAL, "Renamed",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT, limit, null, null);
    }

    private static com.erp.modules.parties.domain.dto.MoneyDto limit(String amount) {
        return new com.erp.modules.parties.domain.dto.MoneyDto(amount, "TZS");
    }

    private InvoiceStatus finalise(SalesInvoiceDto invoice, String approverUid) {
        salesInvoiceService.finalise(invoice.uid(),
                new FinaliseInvoiceRequest(null, null, approverUid));
        return salesInvoiceService.getByUid(invoice.uid()).status();
    }

    private void importLimit(String limit) {
        Map<String, String> cells = new LinkedHashMap<>();
        cells.put("Code", customer.getCode());
        cells.put("Party Type", "INDIVIDUAL");
        cells.put("Display Name", "Renamed");
        cells.put("Customer Kind", "CREDIT_ACCOUNT");
        cells.put("Credit Limit Amount", limit);
        cells.put("Credit Limit Currency", "TZS");
        importHandler.process(company.getId(), new ImportRow(2, cells), ImportMode.COMMIT,
                new ImportContext());
    }

    private long auditRows(String action) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE action = ?", Long.class, action);
    }

    private AppUser asUserWith(String code, String... permissionCodes) {
        setCtx();
        AppUser user = new AppUser(code.toLowerCase(), passwordEncoder.encode("Us3r!Pass1"), code);
        user.setOrganisationId(company.getOrganisation().getId());
        user = users.save(user);
        Set<Permission> granted = new HashSet<>();
        for (String p : permissionCodes) {
            granted.add(permissions.findByCode(p).orElseThrow());
        }
        Role role = new Role(code, code);
        role.setPermissions(granted);
        role = roles.save(role);
        testData.seedMembership(user.getUid(), company.getUid());
        userRoleService.grant(new GrantRoleRequest(user.getUid(), role.getUid(), company.getUid(), null));
        permissionResolver.invalidate();
        RequestContext.set(new RequestContext.Principal(
                user.getId(), user.getUsername(), false, company.getId(), branch.getId(), null,
                user.getOrganisationId()));
        return user;
    }

    private void setCtx() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "cc_root", true, company.getId(), branch.getId(), null));
    }

    private ProductDto stockableProduct(String name, String price) {
        setCtx();
        ProductDto p = productService.create(new CreateProductRequest(
                company.getUid(), null, name, null,
                ProductType.GOODS, true, true, pcsUid, null, VatStatus.STANDARD, null, null, null, null, null, null, null, null, null));
        productService.setPrice(p.uid(),
                new SetProductPriceRequest(priceListUid, new MoneyDto(price, "TZS")));
        return p;
    }

    private void publishAndDispatchReceipt(ProductDto product, BigDecimal qty, BigDecimal cost) {
        StockReceivedPayload payload = new StockReceivedPayload(
                // receipt ref → stock_movements.source_document_uid VARCHAR(26); a 26-char uid, NOT a 35-char "RCPT-DEL-"+uid.
                product.uid(), company.getId(), branch.getId(), Instant.now(),
                List.of(new StockReceivedPayload.LineItem(
                        product.id(), product.uid(), null, qty, cost)));
        txTemplate.execute(s -> {
            outboxPublisher.publish(DomainEventType.STOCK_RECEIVED,
                    // aggregate_uid is VARCHAR(26) — use the 26-char product uid, NOT "RCPT-DEL-"+uid (35 chars).
                    DomainEventType.AGG_GOODS_RECEIPT, product.id(), product.uid(),
                    company.getId(), branch.getId(), payload);
            return null;
        });
        dispatcher.dispatchOne(pendingEvent(DomainEventType.STOCK_RECEIVED));
    }

    private Long pendingEvent(String eventType) {
        return domainEventRepo.findAll().stream()
                .filter(e -> eventType.equals(e.getEventType()))
                .filter(e -> DomainEventStatus.PENDING == e.getStatus())
                .reduce((a, b) -> b)
                .map(DomainEvent::getId)
                .orElseThrow(() -> new AssertionError("No PENDING event of type: " + eventType));
    }
}
