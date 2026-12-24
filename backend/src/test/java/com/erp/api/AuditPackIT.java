package com.erp.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.ar.domain.dto.RecordReceiptRequest;
import com.erp.modules.ar.service.ArGlSeeder;
import com.erp.modules.ar.service.ArReceiptService;
import com.erp.modules.bi.domain.dto.AuditPackDto;
import com.erp.modules.bi.domain.dto.AuditPackSectionDto;
import com.erp.modules.bi.domain.enums.AuditPackSection;
import com.erp.modules.bi.service.AuditPackService;
import com.erp.modules.cashbank.service.CashBankSeeder;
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
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.service.CustomerService;
import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.reporting.export.TabularXlsxRenderer;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * G-59: the audit pack assembled against a real database — every section reads in one snapshot,
 * a section the caller may not see is left out with a reason, and the whole pack renders to one
 * workbook with a sheet per section.
 */
class AuditPackIT extends PostgresIntegrationTest {

    @Autowired private AuditPackService auditPack;
    @Autowired private TabularXlsxRenderer xlsx;
    @Autowired private ArReceiptService receiptService;
    @Autowired private ArGlSeeder arGlSeeder;
    @Autowired private CustomerService customerService;
    @Autowired private ChartOfAccountService chartOfAccountService;
    @Autowired private FiscalCalendarService fiscalCalendarService;
    @Autowired private GlConfigService glConfigService;
    @Autowired private CashBankSeeder cashBankSeeder;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;
    @Autowired private CompanyCalendar calendar;

    private Company company;
    private Branch branch;
    private Long rootId;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        Organisation org = organisations.save(new Organisation("Pack IT Org"));
        company = companies.save(new Company(org, "PACK", "Pack IT Co"));
        branch = branches.save(new Branch(company, "PACK1", "Pack IT Branch"));
        AppUser root = new AppUser("pack_root", passwordEncoder.encode("Root1234!"), "Pack Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        rootId = users.save(root).getId();
        RequestContext.set(new RequestContext.Principal(
                rootId, "pack_root", true, company.getId(), branch.getId(), null));

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        arGlSeeder.seedDefaults(company.getId());
        cashBankSeeder.seedDefaults(company.getId());
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void assemblesEverySectionInOneSnapshot_andRendersOneSheetEach() throws Exception {
        LocalDate today = calendar.today(company.getId());
        String customerUid = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Pack Hotel",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT, null, null, null)).uid();
        receiptService.recordAndAllocate(new RecordReceiptRequest(
                company.getUid(), customerUid, new BigDecimal("750"), "TZS", today, "CASH",
                null, List.of()));
        LocalDate from = today.withDayOfMonth(1);

        AuditPackDto pack = auditPack.assemble(company.getId(), from, today,
                EnumSet.allOf(AuditPackSection.class));

        Map<AuditPackSection, AuditPackSectionDto> bySection = pack.sections().stream()
                .collect(Collectors.toMap(AuditPackSectionDto::section, Function.identity()));
        assertThat(bySection).hasSize(AuditPackSection.values().length);
        for (AuditPackSection s : List.of(AuditPackSection.TRIAL_BALANCE,
                AuditPackSection.JOURNAL_DAY_BOOK, AuditPackSection.AR_RECONCILIATION,
                AuditPackSection.AP_RECONCILIATION, AuditPackSection.INVENTORY_VALUATION,
                AuditPackSection.PAYROLL_RECONCILIATION, AuditPackSection.POSTING_EXCEPTIONS)) {
            assertThat(bySection.get(s).included()).as(s + ": " + bySection.get(s).note()).isTrue();
        }
        // Fixed assets is either produced or left out with a reason — never a silent gap.
        AuditPackSectionDto fa = bySection.get(AuditPackSection.FIXED_ASSET_RECONCILIATION);
        assertThat(fa.included() || fa.note().startsWith("Left out:")).isTrue();
        assertThat(fa.note()).doesNotContain("could not be produced");

        assertThat(pack.trialBalance().closingDebit())
                .isEqualByComparingTo(pack.trialBalance().closingCredit());
        assertThat(pack.dayBook()).isNotEmpty();
        assertThat(pack.arReconciliation().asAt()).isEqualTo(today);
        assertThat(pack.arReconciliation().subLedgerTotal()).isEqualByComparingTo("-750");
        assertThat(pack.arReconciliation().difference()).isEqualByComparingTo("0");
        assertThat(pack.payrollReconciliation().runs()).isEmpty();
        assertThat(pack.postingExceptions()).isEmpty();

        ExportLetterhead.Letterhead head = new ExportLetterhead.Letterhead(
                new ReportCompanyHeaderDto("Pack IT Co", null, null, null, null, null, null,
                        null, null, null, null), null);
        byte[] bytes = xlsx.renderWorkbook(AuditPackController.sheets(pack, head,
                ZonedDateTime.now(ZoneId.of("Africa/Dar_es_Salaam"))));
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertThat(wb.getSheetName(0)).isEqualTo("Contents");
            assertThat(wb.getSheetIndex("Trial Balance")).isPositive();
            assertThat(wb.getSheetIndex("Journal Day Book")).isPositive();
            assertThat(wb.getSheetIndex("AR Reconciliation")).isPositive();
            assertThat(wb.getSheetIndex("Posting Exceptions")).isPositive();
        }
    }

    @Test
    void sectionTheCallerMayNotSee_isLeftOutWithAReason() {
        LocalDate today = calendar.today(company.getId());
        AuditPackDto pack = auditPack.assemble(company.getId(), today.withDayOfMonth(1), today,
                EnumSet.of(AuditPackSection.TRIAL_BALANCE));

        AuditPackSectionDto ap = pack.sections().stream()
                .filter(s -> s.section() == AuditPackSection.AP_RECONCILIATION)
                .findFirst().orElseThrow();
        assertThat(ap.included()).isFalse();
        assertThat(ap.note()).contains("permission");
        assertThat(pack.apReconciliation()).isNull();
        assertThat(pack.trialBalance()).isNotNull();
    }
}
