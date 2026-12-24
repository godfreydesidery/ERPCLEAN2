package com.erp.modules.hr.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.hr.service.StatutoryCalculator.StatutoryResult;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Integration tests for StatutoryCalculator (ADR-0032 D-4, FR-HR-40/41).
 *
 * <p>Acceptance bars:
 * <ol>
 *   <li>PAYE: on gross less employee NSSF (800,000 → 720,000 → band 3 → 60,000).
 *   <li>PAYE: gross below threshold (200,000) → 0 PAYE.
 *   <li>NSSF: 10% employee + 10% employer on pensionable pay (PENSIONABLE basis).
 *   <li>SDL: 0 if headcount < 10 (threshold check).
 *   <li>HESLB: 15% on basic pay.
 * </ol>
 *
 * NOTE: Do NOT run with @Testcontainers on Windows — singleton container pattern only.
 */
class StatutoryCalculatorIT extends PostgresIntegrationTest {

    @Autowired private StatutoryCalculator calculator;
    @Autowired private HrStatutorySeeder statutorySeeder;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;

    private Company company;
    private Long rootId;
    private static final LocalDate PAY_DATE = LocalDate.of(2025, 12, 1);

    @BeforeEach
    void setUp() {
        testData.clearAll();

        Organisation org = organisations.save(new Organisation("Statutory IT Org"));
        company = companies.save(new Company(org, "STATIT", "Statutory IT Co"));
        Branch branch = branches.save(new Branch(company, "STAT1", "Statutory IT Branch"));

        AppUser root = new AppUser("stat_root", passwordEncoder.encode("RootPass1!"), "Stat Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root   = users.save(root);
        rootId = root.getId();

        RequestContext.set(new RequestContext.Principal(
                rootId, "stat_root", true, company.getId(), branch.getId(), null));

        // Seed TZ 2025/26 rates
        statutorySeeder.seedDefaults(company.getId());
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    // =========================================================================
    // Bar 1: PAYE banded — taxable base = gross − employee NSSF (G-01, hr-payroll.md FR-HR-40)
    //   gross 800,000, NSSF employee = 10% of 800,000 pensionable = 80,000
    //   PAYE base = 800,000 − 80,000 = 720,000 → band 3 (lower 520,001, 20%, cumulative 20,000)
    //   excess = 720,000 − 520,001 = 199,999; marginal = 199,999 × 20% = 39,999.80
    //   total = 20,000 + 39,999.80 = 59,999.80 → rounded = 60,000 TZS
    //   (before the fix PAYE was charged on the full 800,000 and came to 78,000)
    // =========================================================================

    @Test
    void paye_gross800k_isChargedOnGrossLessNssf() {
        BigDecimal gross      = new BigDecimal("800000");
        BigDecimal basic      = new BigDecimal("800000");
        BigDecimal pensionable = new BigDecimal("800000");

        StatutoryResult result = calculator.compute(
                company.getId(), PAY_DATE, gross, basic, pensionable, 20, BigDecimal.ZERO, 22);

        assertThat(result.nssfEmployee()).isEqualByComparingTo(new BigDecimal("80000"));
        assertThat(result.paye())
                .as("PAYE for 800k gross = PAYE on 720k (gross less 80k NSSF) = 60,000 TZS")
                .isEqualByComparingTo(new BigDecimal("60000"));
    }

    /** Non-taxable allowance is outside the taxable pay; a non-member gets no NSSF deduction. */
    @Test
    void paye_taxablePayAndNssfMembership() {
        BigDecimal gross = new BigDecimal("800000");       // 700k taxable + 100k non-taxable allowance
        BigDecimal taxable = new BigDecimal("700000");
        BigDecimal basic = new BigDecimal("700000");

        // member: NSSF = 10% of 700k pensionable = 70k → base 630k → 20,000 + (630,000−520,001)×20% = 41,999.80 → 42,000
        StatutoryResult member = calculator.computeForPeriod(
                company.getId(), PAY_DATE, gross, taxable, basic, basic, 20, true);
        assertThat(member.paye()).isEqualByComparingTo(new BigDecimal("42000"));

        // non-member: no deduction → base 700k → 20,000 + (700,000−520,001)×20% = 55,999.80 → 56,000
        StatutoryResult nonMember = calculator.computeForPeriod(
                company.getId(), PAY_DATE, gross, taxable, basic, basic, 20, false);
        assertThat(nonMember.paye()).isEqualByComparingTo(new BigDecimal("56000"));
        // the non-taxable allowance does not change SDL/WCF (still on gross)
        assertThat(nonMember.wcfEmployer()).isEqualByComparingTo(new BigDecimal("4000"));
    }

    // =========================================================================
    // Bar 2: PAYE — gross below 270,000 threshold → 0
    // =========================================================================

    @Test
    void paye_grossBelowThreshold_isZero() {
        BigDecimal gross = new BigDecimal("200000");
        StatutoryResult result = calculator.compute(
                company.getId(), PAY_DATE, gross, gross, gross, 20, BigDecimal.ZERO, 22);

        assertThat(result.paye()).isEqualByComparingTo(BigDecimal.ZERO)
                .as("PAYE below 270k threshold must be zero");
    }

    // =========================================================================
    // Bar 3: NSSF 10% employee + 10% employer on pensionable
    // =========================================================================

    @Test
    void nssf_tenPercentEachSide() {
        BigDecimal gross      = new BigDecimal("600000");
        BigDecimal basic      = new BigDecimal("500000");
        BigDecimal pensionable = new BigDecimal("500000"); // PENSIONABLE basis

        StatutoryResult result = calculator.compute(
                company.getId(), PAY_DATE, gross, basic, pensionable, 20, BigDecimal.ZERO, 22);

        // 10% of 500,000 = 50,000 each
        assertThat(result.nssfEmployee()).isEqualByComparingTo(new BigDecimal("50000"))
                .as("NSSF employee must be 50,000 (10% of 500k pensionable)");
        assertThat(result.nssfEmployer()).isEqualByComparingTo(new BigDecimal("50000"))
                .as("NSSF employer must be 50,000 (10% of 500k pensionable)");
    }

    // =========================================================================
    // Bar 4: SDL → 0 when headcount < 10
    // =========================================================================

    @Test
    void sdl_belowHeadcountThreshold_isZero() {
        BigDecimal gross = new BigDecimal("600000");
        StatutoryResult result = calculator.compute(
                company.getId(), PAY_DATE, gross, gross, gross, 5, BigDecimal.ZERO, 22); // headcount=5 < threshold=10

        assertThat(result.sdlEmployer()).isEqualByComparingTo(BigDecimal.ZERO)
                .as("SDL must be zero when headcount < 10");
    }

    // =========================================================================
    // Bar 5: HESLB 15% on basic
    // =========================================================================

    @Test
    void heslb_fifteenPercentOfBasic() {
        BigDecimal gross = new BigDecimal("700000");
        BigDecimal basic = new BigDecimal("500000"); // HESLB basis = BASIC
        StatutoryResult result = calculator.compute(
                company.getId(), PAY_DATE, gross, basic, basic, 20, BigDecimal.ZERO, 22);

        // 15% of 500,000 = 75,000
        assertThat(result.heslb()).isEqualByComparingTo(new BigDecimal("75000"))
                .as("HESLB must be 75,000 (15% of 500k basic)");
    }

    // =========================================================================
    // Bar 6: setUids are populated when rates exist
    // =========================================================================

    @Test
    void compute_populatesSetUids() {
        BigDecimal gross = new BigDecimal("600000");
        StatutoryResult result = calculator.compute(
                company.getId(), PAY_DATE, gross, gross, gross, 20, BigDecimal.ZERO, 22);

        assertThat(result.payeBandSetUid()).as("PAYE band set uid").isNotNull();
        assertThat(result.nssfSetUid()).as("NSSF set uid").isNotNull();
        assertThat(result.wcfSetUid()).as("WCF set uid").isNotNull();
        assertThat(result.sdlSetUid()).as("SDL set uid").isNotNull();
        assertThat(result.heslbSetUid()).as("HESLB set uid").isNotNull();
    }

    // =========================================================================
    // Bar 7 (Fix #3): unpaid leave pro-rata reduces PAYE taxable gross
    //   gross=600000, 5 unpaid days out of 22 → grossForPeriod=600000*(22-5)/22=463636
    //   below threshold 270000? No. PAYE on 463636: band 2 (lower 270000, 8%, cumul 0)
    //   taxable = 463636 - nssfEmployee; NSSF on grossForPeriod (PENSIONABLE=full basic here)
    //   Key assertion: paye with 5 unpaid days < paye with 0 unpaid days
    // =========================================================================

    @Test
    void unpaidLeave_reducesPayeAndWcf() {
        BigDecimal gross = new BigDecimal("600000");

        StatutoryResult full = calculator.compute(
                company.getId(), PAY_DATE, gross, gross, gross, 20, BigDecimal.ZERO, 22);

        StatutoryResult proRated = calculator.compute(
                company.getId(), PAY_DATE, gross, gross, gross, 20, new BigDecimal("5"), 22);

        assertThat(proRated.paye())
                .isLessThan(full.paye())
                .as("PAYE must be lower when 5 unpaid days taken (pro-rata gross is smaller)");
        assertThat(proRated.wcfEmployer())
                .isLessThan(full.wcfEmployer())
                .as("WCF (GROSS basis) must also be pro-rated with unpaid leave");
    }

    @Test
    void fullUnpaidMonth_grossForPeriodIsZero_payeIsZero() {
        BigDecimal gross = new BigDecimal("600000");

        // all 22 working days are unpaid leave → grossForPeriod = 0
        StatutoryResult result = calculator.compute(
                company.getId(), PAY_DATE, gross, gross, gross, 20, new BigDecimal("22"), 22);

        assertThat(result.paye()).isEqualByComparingTo(BigDecimal.ZERO)
                .as("PAYE must be zero when full month is unpaid leave");
        assertThat(result.wcfEmployer()).isEqualByComparingTo(BigDecimal.ZERO)
                .as("WCF must be zero when full month is unpaid leave");
    }
}
