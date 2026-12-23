package com.erp.modules.fixedassets.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.fixedassets.domain.dto.AssetCategoryDto;
import com.erp.modules.fixedassets.domain.dto.CreateAssetCategoryRequest;
import com.erp.modules.fixedassets.domain.dto.DepreciationScheduleLineDto;
import com.erp.modules.fixedassets.domain.entity.FixedAsset;
import com.erp.modules.fixedassets.domain.enums.DepreciationMethod;
import com.erp.modules.fixedassets.domain.enums.FixedAssetStatus;
import com.erp.modules.fixedassets.repository.FixedAssetRepository;
import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.repository.JournalEntryRepository;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.platform.bootstrap.CompanyProvisioningService;
import com.erp.platform.bulk.BulkImportService;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportReport;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * G-52 / F-26: fixed assets taken on at go-live keep their accumulated depreciation, depreciate the
 * remainder over the remaining life from the month after go-live, post no journal, and tie to the
 * opening trial balance's asset and accumulated-depreciation lines.
 */
class FixedAssetTakeOnImportIT extends PostgresIntegrationTest {

    private static final String HEADER = "Asset Name,Category Code,Cost,Accumulated Depreciation,"
            + "Acquisition Date,Remaining Life (months),Salvage Value,Method,Reducing Rate %,Branch Code\n";

    @Autowired private BulkImportService bulk;
    @Autowired private CompanyProvisioningService provisioning;
    @Autowired private AssetCategoryService categoryService;
    @Autowired private DepreciationScheduleService schedules;
    @Autowired private FixedAssetRepository assets;
    @Autowired private JournalEntryRepository journalEntries;
    @Autowired private GLConfigResolver glConfig;
    @Autowired private TransactionTemplate tx;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData iamTestData;

    private Long companyId;
    private LocalDate goLive;
    private ChartOfAccount assetAccount;
    private ChartOfAccount accumAccount;

    @BeforeEach
    void setUp() {
        iamTestData.clearAll();
        Organisation org = organisations.save(new Organisation("FA-TakeOn-Org"));
        Company co = companies.save(new Company(org, "FATO", "FA Take-on Co"));
        companyId = co.getId();
        Branch br = new Branch(co, "TO-01", "Main");
        br.setDefault(true);
        br = branches.save(br);
        AppUser root = new AppUser("fato_root", passwordEncoder.encode("RootPass12345"), "FA Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root = users.save(root);
        RequestContext.set(new RequestContext.Principal(root.getId(), "fato_root", true, companyId, br.getId(), null));
        provisioning.provisionDefaults(companyId, "TZS", "TZS", List.of("TZS"));

        assetAccount = tx.execute(st -> glConfig.resolve(companyId, GlConfigKey.FIXED_ASSETS));
        accumAccount = tx.execute(st -> glConfig.resolve(companyId, GlConfigKey.ACCUMULATED_DEPRECIATION));
        Long expense = tx.execute(st -> glConfig.resolve(companyId, GlConfigKey.DEPRECIATION_EXPENSE)).getId();
        AssetCategoryDto cat = categoryService.create(new CreateAssetCategoryRequest(
                companyId, "VEH", "Motor Vehicles", DepreciationMethod.STRAIGHT_LINE, 60, null,
                assetAccount.getId(), accumAccount.getId(), expense));
        assertThat(cat.id()).isNotNull();
        goLive = LocalDate.now();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
        iamTestData.clearAll();
    }

    @Test
    void takenOnAsset_keepsItsDepreciation_continuesAfterGoLive_andPostsNoJournal() {
        long journalsBefore = journalEntries.count();
        ImportReport done = run(HEADER
                + "Delivery van,VEH,12000,4000," + goLive.minusYears(2) + ",8,,,,\n"
                + "Old forklift,VEH,5000,5000," + goLive.minusYears(6) + ",0,,,,\n", ImportMode.COMMIT);

        assertThat(done.errors()).as(done.toString()).isZero();
        assertThat(done.created()).isEqualTo(2);
        assertThat(journalEntries.count()).as("no capitalisation journal").isEqualTo(journalsBefore);

        FixedAsset van = assets.findByCompanyIdAndStatus(companyId, FixedAssetStatus.IN_SERVICE).stream()
                .filter(a -> a.getName().equals("Delivery van")).findFirst().orElseThrow();
        assertThat(van.getAccumulatedDepreciation()).isEqualByComparingTo("4000");
        assertThat(van.computeNbv()).isEqualByComparingTo("8000");
        assertThat(van.getDepreciationStartDate()).isEqualTo(goLive.plusMonths(1).withDayOfMonth(1));

        List<DepreciationScheduleLineDto> lines = schedules.listByAsset(van.getUid());
        assertThat(lines).hasSize(8);
        assertThat(lines).allSatisfy(l -> assertThat(l.plannedCharge()).isEqualByComparingTo("1000"));
        assertThat(lines.get(7).accumulatedAfter()).isEqualByComparingTo("12000");

        FixedAsset forklift = assets.findByCompanyIdAndStatus(companyId, FixedAssetStatus.IN_SERVICE).stream()
                .filter(a -> a.getName().equals("Old forklift")).findFirst().orElseThrow();
        assertThat(schedules.listByAsset(forklift.getUid())).as("fully depreciated: never charged again").isEmpty();

        // The opening trial balance carries the GL side and ties to the register.
        String tb = "Account Code,Debit,Credit\n"
                + assetAccount.getAccountCode() + ",17000,\n"
                + accumAccount.getAccountCode() + ",,9000\n"
                + "3000,,8000\n";
        ImportReport tbReport = bulk.run("opening-trial-balance", new MockMultipartFile("file", "tb.csv",
                "text/csv", tb.getBytes(StandardCharsets.UTF_8)), ImportMode.COMMIT,
                Map.of("goLiveDate", goLive.toString()));
        assertThat(tbReport.errors()).as(tbReport.toString()).isZero();
        assertThat(tbReport.notes()).anyMatch(n -> n.startsWith("Fixed asset register (cost) agree"));
        assertThat(tbReport.notes()).anyMatch(n -> n.startsWith("Fixed asset register (accumulated depreciation) agree"));
    }

    @Test
    void aBadRow_savesNoAsset() {
        ImportReport done = run(HEADER
                + "Good van,VEH,12000,4000," + goLive.minusYears(2) + ",8,,,,\n"
                + "Bad van,VEH,12000,13000," + goLive.minusYears(2) + ",8,,,,\n"
                + "Future van,VEH,12000,0," + goLive.plusDays(5) + ",8,,,,\n", ImportMode.COMMIT);
        assertThat(done.errors()).isEqualTo(2);
        assertThat(assets.findByCompanyIdAndStatus(companyId, FixedAssetStatus.IN_SERVICE)).isEmpty();
    }

    private ImportReport run(String csv, ImportMode mode) {
        return bulk.run("fixed-asset-take-on", new MockMultipartFile("file", "fa.csv", "text/csv",
                csv.getBytes(StandardCharsets.UTF_8)), mode, Map.of("goLiveDate", goLive.toString()));
    }
}
