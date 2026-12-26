package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.parties.domain.dto.AgentDto;
import com.erp.modules.parties.domain.dto.CreateAgentRequest;
import com.erp.modules.parties.domain.dto.CreateCustomerRequest;
import com.erp.modules.parties.domain.dto.CustomerDto;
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
import com.erp.modules.products.domain.dto.ProductBarcodeDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.dto.SetProductWeighingRequest;
import com.erp.modules.products.domain.dto.UpdateProductRequest;
import com.erp.modules.products.domain.enums.DimensionType;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.service.PriceListService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.products.service.UnitOfMeasureService;
import com.erp.modules.sales.domain.dto.AddInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.CreateSalesInvoiceRequest;
import com.erp.modules.sales.domain.dto.OverrideLinePriceRequest;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceLineDto;
import com.erp.platform.common.money.MoneyDto;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Labels and in-house barcodes (#493) against real Postgres. */
class ProductLabelIT extends PostgresIntegrationTest {

    @Autowired private SalesInvoiceService salesInvoiceService;
    @Autowired private TaxRateSeeder       taxRateSeeder;
    @Autowired private CustomerService     customerService;
    @Autowired private AgentService        agentService;
    @Autowired private ProductService      productService;
    @Autowired private PriceListService    priceListService;
    @Autowired private UnitOfMeasureService unitService;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository   companies;
    @Autowired private BranchRepository    branches;
    @Autowired private AppUserRepository   users;
    @Autowired private PasswordEncoder     passwordEncoder;
    @Autowired private IamTestData         testData;
    @Autowired private ProductLabelService labelService;

    private Company company;
    private Branch  branch;
    private Long    rootId;

    private String kgUid;         // WEIGHT unit (fractional, 3 dp)
    private String pcsUid;        // COUNT unit
    private String priceListUid;
    private String customerUid;
    private String agentUid;
    private String riceUid;       // base unit KG — the weighed candidate
    private String widgetUid;     // base unit PCS — a normal by-count product

    @BeforeEach
    void setUp() {
        testData.clearAll();

        Organisation org = organisations.save(new Organisation("Weighed IT Org"));
        company = companies.save(new Company(org, "WGH", "Weighed Co"));
        branch  = branches.save(new Branch(company, "WG1", "Weighed Branch"));

        AppUser root = new AppUser("wgh_root", passwordEncoder.encode("R00t!Pass1"), "Weighed Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root   = users.save(root);
        rootId = root.getId();
        RequestContext.set(new RequestContext.Principal(
                rootId, "wgh_root", true, company.getId(), branch.getId(), null));

        taxRateSeeder.seedDefaults(company.getId());

        // KG as a real WEIGHT unit (3 dp, fractional) — an admin can create this directly.
        kgUid = unitService.create(new CreateUnitOfMeasureRequest(
                company.getUid(), "KG", "Kilogram", "kg", DimensionType.WEIGHT, (short) 3, true)).uid();
        pcsUid = unitService.create(new CreateUnitOfMeasureRequest(
                company.getUid(), "PCS", "Pieces")).uid();

        priceListUid = priceListService.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();

        // Loose rice: base unit KG, priced per kg.
        ProductDto rice = productService.create(new CreateProductRequest(
                company.getUid(), null, "Rice (loose)", null,
                ProductType.GOODS, true, true, kgUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null));
        riceUid = rice.uid();
        productService.setPrice(riceUid, new SetProductPriceRequest(priceListUid, new MoneyDto("2000", "TZS")));

        // Normal by-count product: base unit PCS.
        ProductDto widget = productService.create(new CreateProductRequest(
                company.getUid(), null, "Widget", null,
                ProductType.GOODS, true, true, pcsUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null));
        widgetUid = widget.uid();
        productService.setPrice(widgetUid, new SetProductPriceRequest(priceListUid, new MoneyDto("500", "TZS")));

        CustomerDto cust = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Walk-In",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CASH_WALK_IN, null, null, null));
        customerUid = cust.uid();

        AgentDto ag = agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "Counter Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.EXTERNAL, null));
        agentUid = ag.uid();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
        testData.clearAll();
    }

    @Test
    void generatedBarcode_isStable_andScansToTheProduct() {
        ProductBarcodeDto first = productService.generateBarcode(widgetUid);
        assertThat(first.barcode()).startsWith("29").hasSize(13);
        assertThat(first.primary()).isTrue();
        assertThat(productService.generateBarcode(widgetUid).uid()).isEqualTo(first.uid());
        assertThat(productService.lookupBarcode(company.getId(), first.barcode()).productUid())
                .isEqualTo(widgetUid);
        assertThat(productService.generateBarcode(riceUid).barcode()).isNotEqualTo(first.barcode());
    }

    @Test
    void aProductThatHasABarcode_keepsIt() {
        productService.addBarcode(widgetUid, new AddBarcodeRequest("6001087340014", true));
        assertThat(productService.generateBarcode(widgetUid).barcode()).isEqualTo("6001087340014");
        assertThat(productService.listBarcodes(widgetUid)).hasSize(1);
    }

    @Test
    void aCartonBarcode_doesNotCount_asTheItemsOwn() {
        String ctn = unitService.create(new CreateUnitOfMeasureRequest(
                company.getUid(), "CTN", "Carton")).uid();
        productService.addBulkPack(widgetUid,
                new com.erp.modules.products.domain.dto.CreateBulkPackRequest(ctn, new BigDecimal("24")));
        productService.addBarcode(widgetUid, new AddBarcodeRequest("6001087340014", true, ctn));
        ProductBarcodeDto own = productService.generateBarcode(widgetUid);
        assertThat(own.barcode()).startsWith("29");
        assertThat(own.primary()).isFalse();
        Long id = productService.getByUid(widgetUid).id();
        assertThat(labelService.rows(company.getId(), java.util.List.of(id)).get(0).barcode())
                .isEqualTo(own.barcode());
    }

    @Test
    void labelPrice_isWhatTheTillCharges_vatIncluded() {
        Long id = productService.getByUid(widgetUid).id();
        var row = labelService.rows(company.getId(), java.util.List.of(id)).get(0);
        assertThat(row.price()).isEqualTo("TZS 590");   // 500 + 18%
        assertThat(row.barcode()).isNull();

        String inv = salesInvoiceService.create(new CreateSalesInvoiceRequest(
                company.getUid(), customerUid, agentUid, "TZS", null, null)).uid();
        salesInvoiceService.addLine(inv, new AddInvoiceLineRequest(widgetUid, pcsUid, BigDecimal.ONE, null, null));
        assertThat(salesInvoiceService.getByUid(inv).grossTotalAmount()).isEqualByComparingTo("590");
    }

    @Test
    void barcodeSheet_needsABarcode_andTooManyLabelsAreRefused() {
        assertThatThrownBy(() -> labelService.render(sheet(1))).hasMessageContaining("has no barcode");
        assertThatThrownBy(() -> labelService.render(sheet(1201))).hasMessageContaining("at most");
        productService.generateBarcode(widgetUid);
        assertThat(labelService.render(sheet(2))).startsWith("%PDF".getBytes());
    }

    private com.erp.modules.sales.domain.dto.PrintLabelsRequest sheet(int copies) {
        return new com.erp.modules.sales.domain.dto.PrintLabelsRequest(company.getId(),
                com.erp.modules.sales.domain.dto.PrintLabelsRequest.Kind.BARCODE,
                java.util.List.of(new com.erp.modules.sales.domain.dto.PrintLabelsRequest.Item(widgetUid, copies)));
    }
}
