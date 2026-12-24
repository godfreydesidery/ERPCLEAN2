package com.erp.modules.ar.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.ap.repository.SupplierBillRepository;
import com.erp.modules.ap.service.ApGlSeeder;
import com.erp.modules.ar.domain.enums.ArInvoiceSource;
import com.erp.modules.ar.repository.ArInvoiceRepository;
import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.gl.repository.ChartOfAccountRepository;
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
import com.erp.modules.parties.domain.dto.CreateCustomerRequest;
import com.erp.modules.parties.domain.dto.CreateSupplierRequest;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.domain.enums.SupplierKind;
import com.erp.modules.parties.service.CustomerService;
import com.erp.modules.parties.service.SupplierService;
import com.erp.platform.bulk.BulkImportService;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportReport;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * G-52: customer and supplier open items import, and how it ties with the opening trial balance —
 * the GL control is booked exactly once whichever is imported first.
 */
class OpenItemsImportIT extends PostgresIntegrationTest {

    private static final String AR_HEADER = "Customer Code,Document No,Document Date,Due Date,Amount Outstanding,Currency\n";
    private static final String AP_HEADER = "Supplier Code,Supplier Invoice No,Document Date,Due Date,Amount Outstanding,Currency\n";
    private static final String TB_HEADER = "Account Code,Debit,Credit,Branch Code,Memo\n";

    @Autowired private BulkImportService bulk;
    @Autowired private ArGlSeeder arGlSeeder;
    @Autowired private ApGlSeeder apGlSeeder;
    @Autowired private CustomerService customerService;
    @Autowired private SupplierService supplierService;
    @Autowired private ChartOfAccountService chartOfAccountService;
    @Autowired private FiscalCalendarService fiscalCalendarService;
    @Autowired private GlConfigService glConfigService;
    @Autowired private ChartOfAccountRepository accounts;
    @Autowired private JournalLineRepository lines;
    @Autowired private ArInvoiceRepository invoices;
    @Autowired private SupplierBillRepository bills;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;

    private Company company;
    private LocalDate goLive;
    private String customerCode;
    private String supplierCode;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        Organisation org = organisations.save(new Organisation("OI IT Org"));
        company = companies.save(new Company(org, "OIC", "OI IT Co"));
        Branch branch = branches.save(new Branch(company, "OI1", "OI Branch"));
        AppUser root = new AppUser("oi_root", passwordEncoder.encode("RootPass1!"), "OI Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root = users.save(root);
        RequestContext.set(new RequestContext.Principal(
                root.getId(), "oi_root", true, company.getId(), branch.getId(), null));

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        arGlSeeder.seedDefaults(company.getId());
        apGlSeeder.seedDefaults(company.getId());
        goLive = LocalDate.now();

        customerCode = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "OI Customer",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT, null, null, null)).code();
        supplierCode = supplierService.create(new CreateSupplierRequest(
                company.getId(), PartyType.INDIVIDUAL, "OI Supplier",
                null, null, null, null, null, null, null, null, null, null, null, null,
                SupplierKind.GOODS, null, null)).code();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void itemsFirst_bookTheControls_andTheTrialBalanceBooksOnlyTheRest() {
        ImportReport ar = run("customer-open-items", AR_HEADER
                + customerCode + ",INV-1," + goLive + ",," + "1200,\n"
                + customerCode + ",INV-2," + goLive + ",," + "800,\n", Map.of());
        assertThat(ar.errors()).as(ar.toString()).isZero();
        assertThat(ar.created()).isEqualTo(2);
        assertThat(balance("1200")).isEqualByComparingTo("2000");

        ImportReport ap = run("supplier-open-items", AP_HEADER
                + supplierCode + ",SUP-9," + goLive + ",," + "700,\n", Map.of());
        assertThat(ap.errors()).as(ap.toString()).isZero();
        assertThat(balance("2100")).isEqualByComparingTo("-700");
        assertThat(balance("3100")).isEqualByComparingTo("-1300");

        ImportReport tb = run("opening-trial-balance", TB_HEADER
                + "1200,2000,,,\n2100,,700,,\n1000,500,,,\n3000,,1800,,\n",
                Map.of("goLiveDate", goLive.toString()));
        assertThat(tb.errors()).as(tb.toString()).isZero();
        assertThat(balance("1200")).as("AR booked once").isEqualByComparingTo("2000");
        assertThat(balance("2100")).as("AP booked once").isEqualByComparingTo("-700");
        assertThat(balance("3100")).as("opening equity cleared").isEqualByComparingTo("0");
        assertThat(tb.notes()).anyMatch(n -> n.startsWith("Customer open items agree"));
        assertThat(tb.notes()).anyMatch(n -> n.startsWith("Supplier open items agree"));
    }

    @Test
    void trialBalanceFirst_itemsGoToTheSubLedgerOnly_andMustTie() {
        ImportReport tb = run("opening-trial-balance", TB_HEADER
                + "1200,3000,,,\n2100,,2000,,\n3000,,1000,,\n",
                Map.of("goLiveDate", goLive.toString(), "acceptDifferences", "true"));
        assertThat(tb.errors()).as(tb.toString()).isZero();

        ImportReport ar = run("customer-open-items", AR_HEADER
                + customerCode + ",INV-1," + goLive + ",," + "3000,\n", Map.of());
        assertThat(ar.errors()).as(ar.toString()).isZero();
        assertThat(balance("1200")).as("no second AR posting").isEqualByComparingTo("3000");
        assertThat(ar.notes()).anyMatch(n -> n.startsWith("They agree"));
        assertThat(invoices.sumOpeningBalanceBase(company.getId())).isEqualByComparingTo("3000");

        ImportReport apShort = run("supplier-open-items", AP_HEADER
                + supplierCode + ",SUP-1," + goLive + ",," + "1500,\n", Map.of());
        assertThat(apShort.errors()).isEqualTo(1);
        assertThat(apShort.rows()).anyMatch(r -> r.rowNumber() == 0 && r.message().contains("500.00"));
        assertThat(bills.sumOpeningBalanceBase(company.getId())).as("nothing saved").isEqualByComparingTo("0");

        ImportReport apAccepted = run("supplier-open-items", AP_HEADER
                + supplierCode + ",SUP-1," + goLive + ",," + "1500,\n", Map.of("acceptDifferences", "true"));
        assertThat(apAccepted.errors()).as(apAccepted.toString()).isZero();
        assertThat(balance("2100")).as("no second AP posting").isEqualByComparingTo("-2000");
        assertThat(bills.sumOpeningBalanceBase(company.getId())).isEqualByComparingTo("1500");
    }

    @Test
    void aBadRow_savesNothing() {
        ImportReport ar = run("customer-open-items", AR_HEADER
                + customerCode + ",INV-1," + goLive + ",," + "100,\n"
                + customerCode + ",INV-1," + goLive + ",," + "100,\n"
                + "NOPE,INV-3," + goLive + ",," + "100,\n", Map.of());
        assertThat(ar.errors()).isEqualTo(2);
        assertThat(ar.mode()).isEqualTo(ImportMode.COMMIT);
        assertThat(invoices.findAll().stream()
                .filter(i -> i.getCompanyId().equals(company.getId()))
                .filter(i -> i.getSource() == ArInvoiceSource.OPENING_BALANCE)).isEmpty();
        assertThat(balance("1200")).isEqualByComparingTo("0");
    }

    private ImportReport run(String key, String csv, Map<String, String> params) {
        return bulk.run(key, new MockMultipartFile("file", key + ".csv", "text/csv",
                csv.getBytes(StandardCharsets.UTF_8)), ImportMode.COMMIT, new HashMap<>(params));
    }

    private BigDecimal balance(String code) {
        ChartOfAccount a = accounts.findByCompanyIdAndAccountCode(company.getId(), code).orElseThrow();
        BigDecimal b = lines.accountBalance(company.getId(), a.getId());
        return b == null ? BigDecimal.ZERO : b;
    }
}
