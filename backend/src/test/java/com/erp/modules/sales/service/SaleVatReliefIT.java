package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import com.erp.modules.parties.domain.enums.AgentKind;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.service.AgentService;
import com.erp.modules.parties.service.CustomerService;
import com.erp.modules.products.domain.dto.CreatePriceListRequest;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.CreateUnitOfMeasureRequest;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.service.PriceListService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.products.service.UnitOfMeasureService;
import com.erp.modules.sales.domain.dto.AddInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.AddPaymentRequest;
import com.erp.modules.sales.domain.dto.CreateSalesInvoiceRequest;
import com.erp.modules.sales.domain.dto.FinaliseInvoiceRequest;
import com.erp.modules.sales.domain.dto.MarkInvoiceExportRequest;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.UpdateSalesSettingsRequest;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.domain.enums.VatReliefKind;
import com.erp.platform.common.money.MoneyDto;
import com.erp.platform.common.tax.VatFacts;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** ADR-0082 against a real database: exempt customers, exports, non-VAT companies, buyer details. */
class SaleVatReliefIT extends PostgresIntegrationTest {

    @Autowired private IamTestData testData;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private SalesInvoiceService invoices;
    @Autowired private TaxRateSeeder taxRates;
    @Autowired private SalesSettingsService salesSettings;
    @Autowired private CustomerService customers;
    @Autowired private AgentService agents;
    @Autowired private ProductService products;
    @Autowired private PriceListService priceLists;
    @Autowired private UnitOfMeasureService units;
    @Autowired private VatFacts vatFacts;

    private Company company;
    private String agentUid;
    private String unitUid;
    private String productUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        Organisation org = organisations.save(new Organisation("Relief Org"));
        company = companies.save(new Company(org, "RLF", "Relief Co"));
        Branch branch = new Branch(company, "RL-1", "Main");
        branch.setDefault(true);
        branch = branches.save(branch);
        AppUser root = new AppUser("relief_root", "x", "Relief Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root = users.save(root);
        RequestContext.set(new RequestContext.Principal(root.getId(), root.getUsername(), true,
                company.getId(), branch.getId(), null));
        taxRates.seedDefaults(company.getId());
        salesSettings.update(new UpdateSalesSettingsRequest(company.getUid(), false, null, "TZS", true));
        unitUid = units.create(new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces")).uid();
        String list = priceLists.create(new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail",
                null, null, null, true, true, null)).uid();
        productUid = products.create(new CreateProductRequest(company.getUid(), null, "Widget", null,
                ProductType.GOODS, true, true, unitUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null)).uid();
        products.setPrice(productUid, new SetProductPriceRequest(list, new MoneyDto("1180", "TZS")));
        agentUid = agents.create(new CreateAgentRequest(company.getId(), PartyType.INDIVIDUAL, "Agent",
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.EXTERNAL, null)).uid();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void ordinarySale_keepsVat_andTheInvoiceKeepsTheBuyersDetails() {
        SalesInvoiceDto done = finalise(invoiceWithLine(customer(false, null)));

        assertTotals(done, "1000", "180", "1180");
        assertThat(done.vatReliefKind()).isNull();
        assertThat(done.buyerName()).isEqualTo("Buyer Legal Ltd");
        assertThat(done.buyerTin()).isEqualTo("100-200-300");
        assertThat(done.buyerVrn()).isEqualTo("40-000001-A");
        assertThat(done.buyerAddress()).isEqualTo("Plot 1, Main Road");
    }

    @Test
    void exemptCustomer_paysThePriceWithoutVat_inTheExemptBand() {
        SalesInvoiceDto done = finalise(invoiceWithLine(customer(true, "CERT-9")));

        assertTotals(done, "1000", "0", "1000");
        assertThat(done.vatReliefKind()).isEqualTo(VatReliefKind.EXEMPT_CUSTOMER);
        assertThat(done.vatReliefRef()).isEqualTo("CERT-9");
        assertThat(done.taxSummary()).contains("EXEMPT").doesNotContain("STANDARD");
    }

    @Test
    void exemptCustomerWithoutACertificate_isStillChargedVat() {
        assertTotals(finalise(invoiceWithLine(customer(true, null))), "1000", "180", "1180");
    }

    @Test
    void export_takesVatOffTheDraft_andKeepsTheShareOfAFixedDiscount() {
        SalesInvoiceDto draft = invoiceWithLine(customer(false, null));
        SalesInvoiceDto exported = invoices.markExport(draft.uid(), new MarkInvoiceExportRequest("EXP-7"));
        assertTotals(exported, "1000", "0", "1000");

        // A line added afterwards is priced the same way.
        addLine(exported.uid());
        SalesInvoiceDto done = finalise(invoices.getByUid(exported.uid()));
        assertTotals(done, "2000", "0", "2000");
        assertThat(done.vatReliefKind()).isEqualTo(VatReliefKind.EXPORT);
        assertThat(done.taxSummary()).contains("ZERO_RATED").doesNotContain("STANDARD");
        assertThatThrownBy(() -> invoices.markExport(done.uid(), new MarkInvoiceExportRequest("EXP-8")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void export_isRefusedForAnExemptCustomer() {
        SalesInvoiceDto draft = invoiceWithLine(customer(true, "CERT-9"));
        assertThatThrownBy(() -> invoices.markExport(draft.uid(), new MarkInvoiceExportRequest("EXP-7")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("already exempt");
    }

    @Test
    void companyNotRegisteredForVat_chargesNone_atTheFullPrice_andClaimsNone() {
        company.setVatRegistered(false);
        companies.saveAndFlush(company);

        SalesInvoiceDto done = finalise(invoiceWithLine(customer(true, "CERT-9")));

        assertTotals(done, "1180", "0", "1180");
        assertThat(done.vatReliefKind()).isNull();
        assertThat(invoices.listTaxRates(company.getId()))
                .isNotEmpty().allSatisfy(r -> assertThat(r.rate()).isEqualByComparingTo("0"));
        assertThatThrownBy(() -> vatFacts.assertMayClaim(company.getId(), BigDecimal.ONE))
                .isInstanceOf(IllegalArgumentException.class);
        vatFacts.assertMayClaim(company.getId(), BigDecimal.ZERO);
    }

    private String customer(boolean exempt, String certificate) {
        return customers.create(new CreateCustomerRequest(company.getId(), PartyType.INDIVIDUAL, "Buyer",
                "Buyer Legal Ltd", "100-200-300", true, "40-000001-A", null, null, null, null,
                "Plot 1, Main Road", null, null, null, CustomerKind.CASH_WALK_IN, null, null, null,
                null, null, null, null, exempt, certificate, null)).uid();
    }

    private SalesInvoiceDto invoiceWithLine(String customerUid) {
        SalesInvoiceDto inv = invoices.create(new CreateSalesInvoiceRequest(
                company.getUid(), customerUid, agentUid, "TZS", null, null, null));
        addLine(inv.uid());
        return invoices.getByUid(inv.uid());
    }

    private void addLine(String invoiceUid) {
        invoices.addLine(invoiceUid, new AddInvoiceLineRequest(
                productUid, unitUid, BigDecimal.ONE, null, null, null, null, null, null));
    }

    private SalesInvoiceDto finalise(SalesInvoiceDto inv) {
        invoices.addPayment(inv.uid(), new AddPaymentRequest(TenderType.CASH,
                inv.grossTotalAmount(), "TZS", null));
        invoices.finalise(inv.uid(), new FinaliseInvoiceRequest());
        return invoices.getByUid(inv.uid());
    }

    private static void assertTotals(SalesInvoiceDto inv, String net, String vat, String gross) {
        assertThat(inv.netTotalAmount()).isEqualByComparingTo(net);
        assertThat(inv.vatTotalAmount()).isEqualByComparingTo(vat);
        assertThat(inv.grossTotalAmount()).isEqualByComparingTo(gross);
    }
}
