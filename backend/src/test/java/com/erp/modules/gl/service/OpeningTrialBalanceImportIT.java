package com.erp.modules.gl.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.ar.domain.dto.SetOpeningBalanceRequest;
import com.erp.modules.ar.service.ArGlSeeder;
import com.erp.modules.ar.service.ArOpeningBalanceService;
import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.gl.domain.entity.JournalEntry;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.repository.ChartOfAccountRepository;
import com.erp.modules.gl.repository.JournalEntryRepository;
import com.erp.modules.gl.repository.JournalLineRepository;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.parties.domain.dto.CreateCustomerRequest;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.service.CustomerService;
import com.erp.platform.bulk.BulkImportService;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportReport;
import com.erp.platform.bulk.RowAction;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * G-52 / F-01: the opening trial balance import books one balanced OPENING_BALANCE journal on the
 * go-live date, can reach control accounts (VAT, PAYE) that manual journals refuse, books only the
 * difference from what the GL already holds (so a sub-ledger opening posted first is never doubled),
 * refuses an unbalanced file or a control account that disagrees with its sub-ledger unless the user
 * opts in, and is all-or-nothing.
 */
class OpeningTrialBalanceImportIT extends PostgresIntegrationTest {

    private static final String KEY = "opening-trial-balance";
    private static final String HEADER = "Account Code,Debit,Credit,Branch Code,Memo\n";

    @Autowired private BulkImportService bulk;
    @Autowired private ArOpeningBalanceService arOpening;
    @Autowired private ArGlSeeder arGlSeeder;
    @Autowired private CustomerService customerService;
    @Autowired private ChartOfAccountService chartOfAccountService;
    @Autowired private FiscalCalendarService fiscalCalendarService;
    @Autowired private GlConfigService glConfigService;
    @Autowired private ChartOfAccountRepository accounts;
    @Autowired private JournalEntryRepository entries;
    @Autowired private JournalLineRepository lines;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;

    private Company company;
    private Branch branch;
    private LocalDate goLive;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        Organisation org = organisations.save(new Organisation("OTB IT Org"));
        company = companies.save(new Company(org, "OTB", "OTB IT Co"));
        branch = branches.save(new Branch(company, "OTB1", "OTB Branch"));
        AppUser root = new AppUser("otb_root", passwordEncoder.encode("RootPass1!"), "OTB Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root = users.save(root);
        RequestContext.set(new RequestContext.Principal(
                root.getId(), "otb_root", true, company.getId(), branch.getId(), null));

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        arGlSeeder.seedDefaults(company.getId());
        goLive = LocalDate.now();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void balancedFile_booksControlAccounts_asOneOpeningJournal() {
        String csv = HEADER
                + "1000,7000,,,Cash in safe\n"
                + "2200,,1500,,VAT owing at go-live\n"   // TAX control — refused by manual journals
                + "2500,,500,,PAYE owing\n"              // TAX control
                + "3000,,5000,,Capital\n";

        ImportReport preview = run(csv, ImportMode.VALIDATE, Map.of());
        assertThat(preview.errors()).as(preview.toString()).isZero();
        assertThat(openingEntries()).as("validate writes nothing").isEmpty();

        ImportReport done = run(csv, ImportMode.COMMIT, Map.of());
        assertThat(done.errors()).as(done.toString()).isZero();
        assertThat(done.created()).isEqualTo(4);
        assertThat(done.atomic()).isTrue();

        List<JournalEntry> opening = openingEntries();
        assertThat(opening).hasSize(1);
        JournalEntry e = opening.get(0);
        assertThat(e.getPostingDate()).isEqualTo(goLive);
        assertThat(e.getSourceRef()).isEqualTo("OPENING-TB:" + goLive);
        assertThat(e.getTotalDebit()).isEqualByComparingTo("7000");
        assertThat(balance("1000")).isEqualByComparingTo("7000");
        assertThat(balance("2200")).isEqualByComparingTo("-1500");
        assertThat(balance("2500")).isEqualByComparingTo("-500");
        assertThat(balance("3000")).isEqualByComparingTo("-5000");
        assertThat(done.notes()).anyMatch(n -> n.contains("Control accounts booked") && n.contains("2200"));

        // Re-importing the same file books nothing more — the GL already holds every balance.
        ImportReport again = run(csv, ImportMode.COMMIT, Map.of());
        assertThat(again.errors()).isZero();
        assertThat(again.created()).isZero();
        assertThat(openingEntries()).hasSize(1);
    }

    @Test
    void unbalancedFile_isRefused_unlessADifferenceAccountIsChosen() {
        String csv = HEADER + "1000,1000,,,\n3000,,900,,\n";

        ImportReport refused = run(csv, ImportMode.COMMIT, Map.of());
        assertThat(refused.errors()).isEqualTo(1);
        assertThat(refused.rows()).anyMatch(r -> r.rowNumber() == 0
                && r.message().contains("differ by 100.00"));
        assertThat(openingEntries()).as("all or nothing").isEmpty();

        ImportReport booked = run(csv, ImportMode.COMMIT, Map.of("balancingAccount", "3100"));
        assertThat(booked.errors()).as(booked.toString()).isZero();
        assertThat(balance("3100")).isEqualByComparingTo("-100");
        assertThat(booked.notes()).anyMatch(n -> n.contains("difference of 100.00"));
    }

    @Test
    void arOpenItemsPostedFirst_areNotDoubled_andOpeningEquityIsCleared() {
        String customerUid = customer();
        arOpening.setOpeningBalance(new SetOpeningBalanceRequest(company.getUid(), customerUid,
                new BigDecimal("5000"), "TZS", goLive, goLive.plusDays(30), "INV-OLD-1"));
        assertThat(balance("1200")).isEqualByComparingTo("5000");
        assertThat(balance("3100")).isEqualByComparingTo("-5000");

        String csv = HEADER + "1200,5000,,,\n1000,2000,,,\n3000,,7000,,\n";
        ImportReport done = run(csv, ImportMode.COMMIT, Map.of());

        assertThat(done.errors()).as(done.toString()).isZero();
        assertThat(balance("1200")).as("AR not doubled").isEqualByComparingTo("5000");
        assertThat(balance("3100")).as("opening equity cleared").isEqualByComparingTo("0");
        assertThat(balance("3000")).isEqualByComparingTo("-7000");
        assertThat(done.notes()).anyMatch(n -> n.startsWith("Customer open items agree"));
        assertThat(done.rows()).anyMatch(r -> "1200".equals(r.reference()) && r.action() == RowAction.SKIP);
    }

    @Test
    void controlAccountDisagreeingWithItsSubLedger_isRefused_unlessAccepted() {
        String customerUid = customer();
        arOpening.setOpeningBalance(new SetOpeningBalanceRequest(company.getUid(), customerUid,
                new BigDecimal("5000"), "TZS", goLive, goLive.plusDays(30), "INV-OLD-1"));

        String csv = HEADER + "1200,6000,,,\n3000,,6000,,\n";
        ImportReport refused = run(csv, ImportMode.COMMIT, Map.of());
        assertThat(refused.errors()).isEqualTo(1);
        assertThat(refused.rows()).anyMatch(r -> r.rowNumber() == 0
                && r.message().contains("Customer open items"));
        assertThat(balance("1200")).isEqualByComparingTo("5000");

        ImportReport accepted = run(csv, ImportMode.COMMIT, Map.of("acceptDifferences", "true"));
        assertThat(accepted.errors()).as(accepted.toString()).isZero();
        assertThat(balance("1200")).isEqualByComparingTo("6000");
        assertThat(accepted.notes()).anyMatch(n -> n.startsWith("Accepted difference"));
    }

    @Test
    void accountWithABalanceOutsideTheFile_isNamed() {
        // A prior opening on 1000 that the new file does not mention.
        run(HEADER + "1000,100,,,\n3000,,100,,\n", ImportMode.COMMIT, Map.of());

        ImportReport refused = run(HEADER + "1100,100,,,\n3000,,100,,\n", ImportMode.COMMIT, Map.of());
        assertThat(refused.errors()).isEqualTo(1);
        assertThat(refused.rows()).anyMatch(r -> r.rowNumber() == 0 && r.message().contains("1000"));

        ImportReport cleared = run(HEADER + "1100,100,,,\n3000,,100,,\n1000,0,,,\n",
                ImportMode.COMMIT, Map.of());
        assertThat(cleared.errors()).as(cleared.toString()).isZero();
        assertThat(balance("1000")).isEqualByComparingTo("0");
        assertThat(balance("1100")).isEqualByComparingTo("100");
    }

    @Test
    void rowErrorsAndMixedBranches_bookNothing() {
        ImportReport bad = run(HEADER + "9999,100,,,\n3000,,100,,\n", ImportMode.COMMIT, Map.of());
        assertThat(bad.errors()).isEqualTo(1);
        assertThat(bad.rows().get(0).message()).contains("9999");

        ImportReport mixed = run(HEADER + "1000,100,,OTB1,\n3000,,100,,\n", ImportMode.COMMIT, Map.of());
        assertThat(mixed.errors()).isEqualTo(1);
        assertThat(openingEntries()).isEmpty();

        ImportReport perBranch = run(HEADER + "1000,100,,OTB1,\n3000,,100,OTB1,\n",
                ImportMode.COMMIT, Map.of());
        assertThat(perBranch.errors()).as(perBranch.toString()).isZero();
        assertThat(openingEntries()).singleElement()
                .satisfies(e -> assertThat(e.getBranchId()).isEqualTo(branch.getId()));
    }

    // ------------------------------------------------------------------------------------------

    private ImportReport run(String csv, ImportMode mode, Map<String, String> extra) {
        Map<String, String> params = new HashMap<>(extra);
        params.put("goLiveDate", goLive.toString());
        return bulk.run(KEY, new MockMultipartFile("file", "otb.csv", "text/csv",
                csv.getBytes(StandardCharsets.UTF_8)), mode, params);
    }

    private List<JournalEntry> openingEntries() {
        return entries.findAll().stream()
                .filter(e -> e.getCompanyId().equals(company.getId()))
                .filter(e -> e.getSourceType() == JournalSourceType.OPENING_BALANCE)
                .filter(e -> e.getSourceRef() != null && e.getSourceRef().startsWith("OPENING-TB:"))
                .toList();
    }

    private BigDecimal balance(String code) {
        ChartOfAccount a = accounts.findByCompanyIdAndAccountCode(company.getId(), code).orElseThrow();
        BigDecimal b = lines.accountBalance(company.getId(), a.getId());
        return b == null ? BigDecimal.ZERO : b;
    }

    private String customer() {
        return customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "OTB Customer",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT, null, null, null)).uid();
    }
}
