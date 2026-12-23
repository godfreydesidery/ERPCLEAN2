package com.erp.modules.tax.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.ap.service.ApGlSeeder;
import com.erp.modules.ar.service.ArGlSeeder;
import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDraft.LineDraft;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.parties.domain.dto.CreateSupplierRequest;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.domain.enums.SupplierKind;
import com.erp.modules.parties.service.SupplierService;
import com.erp.modules.tax.domain.dto.FileVatReturnRequest;
import com.erp.modules.tax.domain.dto.OpenVatReturnRequest;
import com.erp.modules.tax.domain.dto.VatGlTieOutDto;
import com.erp.modules.tax.domain.dto.VatPriorPeriodDto;
import com.erp.modules.tax.domain.dto.VatReturnDto;
import com.erp.modules.tax.domain.dto.VatScheduleDto;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * G-20 / F-17 / TZ-G11 / INT-G18 — a document dated into an already-FILED VAT month is carried by
 * the next return filed after it was entered (once, at its original date), filing clears the
 * control account it left behind, and the return ties out to the ledger with the difference
 * explained.
 */
class VatPriorPeriodIT extends PostgresIntegrationTest {

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedClock() {
            // Year-end of the current year: every test month has ended (the filing guard).
            return Clock.fixed(Instant.parse(LocalDate.now().getYear() + "-12-31T12:00:00Z"),
                    ZoneOffset.UTC);
        }
    }

    @Autowired private SupplierService        supplierService;
    @Autowired private GLPostingService       glPosting;
    @Autowired private GLConfigResolver       glConfig;
    @Autowired private ChartOfAccountService  chartOfAccountService;
    @Autowired private FiscalCalendarService  fiscalCalendarService;
    @Autowired private GlConfigService        glConfigService;
    @Autowired private ApGlSeeder             apGlSeeder;
    @Autowired private ArGlSeeder             arGlSeeder;
    @Autowired private VatReturnService       vatReturnService;
    @Autowired private VatReturnScheduleQuery schedules;
    @Autowired private VatPriorPeriodQuery    priorPeriod;
    @Autowired private VatGlTieOutQuery       tieOut;
    @Autowired private JdbcTemplate           jdbc;
    @Autowired private PlatformTransactionManager txManager;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository      companies;
    @Autowired private BranchRepository       branches;
    @Autowired private AppUserRepository      users;
    @Autowired private PasswordEncoder        passwordEncoder;
    @Autowired private IamTestData            testData;

    private static final AtomicInteger SEQ = new AtomicInteger();

    private Company company;
    private Branch  branch;
    private Long    rootId;
    private String  companyUid;
    private Long    supplierId;
    private YearMonth m1;
    private YearMonth m2;
    private YearMonth m3;
    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        Organisation org = organisations.save(new Organisation("VAT PP IT Org"));
        company    = companies.save(new Company(org, "VATPP", "VAT PP IT Co"));
        branch     = branches.save(new Branch(company, "VATPP1", "VAT PP IT Branch"));
        companyUid = company.getUid();

        AppUser root = new AppUser("vatpp_root", passwordEncoder.encode("VatPp0t1!xx"), "VAT PP Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        rootId = users.save(root).getId();
        asRoot();

        supplierId = supplierService.create(new CreateSupplierRequest(
                company.getId(), PartyType.INDIVIDUAL, "VAT PP Supplier",
                null, null, null, null, null, null, null, null, null, null, null, null,
                SupplierKind.GOODS, null, null)).id();

        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        apGlSeeder.seedDefaults(company.getId());
        arGlSeeder.seedDefaults(company.getId());

        int year = LocalDate.now().getYear();
        m1 = YearMonth.of(year, 1);
        m2 = YearMonth.of(year, 2);
        m3 = YearMonth.of(year, 3);
        tx = new TransactionTemplate(txManager);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void billMatchedAfterItsMonthWasFiled_isCarriedOnceByTheNextReturn_andTheLedgerTiesOut() {
        // ---- January: one bill, filed -----------------------------------------------------------
        postedBill(m1.atDay(10), new BigDecimal("2000"), new BigDecimal("360"), null);
        VatReturnDto jan = vatReturnService.open(open(m1));
        assertThat(jan.inputVat()).isEqualByComparingTo("360");
        VatReturnDto janFiled = vatReturnService.file(jan.uid(),
                new FileVatReturnRequest("TRA-JAN", m2.atDay(15)));

        // ---- After filing: a January bill keyed and matched a day later --------------------------
        String late = postedBill(m1.atDay(20), new BigDecimal("1000"), new BigDecimal("180"),
                Instant.now().plus(1, ChronoUnit.DAYS));
        // ...and a non-document journal on VAT Payable in February (an opening-balance entry —
        // manual journals cannot touch the VAT control accounts).
        manualVatPayableDebit(m2.atDay(5), new BigDecimal("50"));

        // The filed January return is untouched; the tie-out explains the ledger's extra 180.
        assertThat(vatReturnService.getByUid(janFiled.uid()).inputVat()).isEqualByComparingTo("360");
        VatGlTieOutDto janTie = tieOut.forReturn(janFiled.uid());
        assertThat(janTie.input().returnVat()).isEqualByComparingTo("360");
        assertThat(janTie.input().glMovement()).isEqualByComparingTo("540");
        assertThat(janTie.input().difference()).isEqualByComparingTo("-180");
        assertThat(janTie.input().items()).singleElement().satisfies(i -> {
            assertThat(i.kind()).isEqualTo("ENTERED_AFTER_FILING");
            assertThat(i.amount()).isEqualByComparingTo("-180");
        });
        assertThat(janTie.input().unexplained()).isEqualByComparingTo("0");
        VatScheduleDto janPurchases = schedules.purchases(janFiled.uid());
        assertThat(janPurchases.rows())
                .as("the filed January schedule still reproduces the filed figure").hasSize(1);
        assertThat(janPurchases.totalVat()).isEqualByComparingTo("360");

        // ---- February (DRAFT) carries the late bill at its original date ------------------------
        VatReturnDto feb = vatReturnService.open(open(m2));
        assertThat(feb.inputVat()).as("February input = the carried January bill")
                .isEqualByComparingTo("180");
        VatPriorPeriodDto febPrior = priorPeriod.forReturn(feb.uid());
        assertThat(febPrior.carried()).isTrue();
        assertThat(febPrior.inputVat()).isEqualByComparingTo("180");
        assertThat(febPrior.lines()).singleElement().satisfies(l -> {
            assertThat(l.documentType()).isEqualTo("BILL");
            assertThat(l.originalDate()).isEqualTo(m1.atDay(20));
            assertThat(l.originalReturn()).isEqualTo(janFiled.returnNumber());
            assertThat(l.ourReference()).isEqualTo(late);
        });
        assertThat(febPrior.notCarried()).isEmpty();
        VatScheduleDto febPurchases = schedules.purchases(feb.uid());
        assertThat(febPurchases.rows()).extracting(VatScheduleDto.Row::documentType)
                .containsExactly("PRIOR_BILL");
        assertThat(febPurchases.totalVat()).isEqualByComparingTo(feb.inputVat());

        // A later DRAFT does not take it while February (which carries it first) is open.
        VatReturnDto mar = vatReturnService.open(open(m3));
        assertThat(mar.inputVat()).isEqualByComparingTo("0");

        // Tie-out of the February draft: the carried bill and the other journal explain it all.
        VatGlTieOutDto febTie = tieOut.forReturn(feb.uid());
        assertThat(febTie.input().glMovement()).isEqualByComparingTo("0");
        assertThat(febTie.input().difference()).isEqualByComparingTo("180");
        assertThat(febTie.input().items()).singleElement().satisfies(i -> {
            assertThat(i.kind()).isEqualTo("PRIOR_PERIOD_ON_RETURN");
            assertThat(i.date()).isEqualTo(m1.atDay(20));
            assertThat(i.amount()).isEqualByComparingTo("180");
        });
        assertThat(febTie.input().unexplained()).isEqualByComparingTo("0");
        assertThat(febTie.output().glMovement()).as("the opening-balance debit lowers the 2200 movement")
                .isEqualByComparingTo("-50");
        assertThat(febTie.output().difference()).isEqualByComparingTo("50");
        assertThat(febTie.output().items()).singleElement().satisfies(i -> {
            assertThat(i.kind()).isEqualTo("OTHER_GL_ENTRY");
            assertThat(i.journalUid()).isNotBlank();
            assertThat(i.amount()).isEqualByComparingTo("50");
        });
        assertThat(febTie.output().unexplained()).isEqualByComparingTo("0");

        // ---- File February: the settlement clears what the late bill left on VAT Input ----------
        VatReturnDto febFiled = vatReturnService.file(feb.uid(),
                new FileVatReturnRequest("TRA-FEB", m3.atDay(15)));
        assertThat(febFiled.inputVat()).isEqualByComparingTo("180");
        // The late bill was "entered" a day ahead of the wall clock: file February two days on, as
        // it would really have been, so the bill sits before February's filing.
        jdbc.update("UPDATE vat_returns SET filed_at = filed_at + interval '2 days' WHERE uid = ?",
                feb.uid());
        assertThat(balance("1400")).as("VAT Input clears to zero").isEqualByComparingTo("0");

        // The filed February still shows the line it carried; March does not count it again.
        assertThat(priorPeriod.forReturn(febFiled.uid()).lines()).hasSize(1);
        VatReturnDto marAgain = vatReturnService.recompute(mar.uid());
        assertThat(marAgain.inputVat()).as("carried once only").isEqualByComparingTo("0");
        assertThat(priorPeriod.forReturn(mar.uid()).lines()).isEmpty();
    }

    @Test
    void aPreviousReturnFiledBeforeTheCarryExisted_isNotSweptAgain_butItsMissesAreListed() {
        postedBill(m1.atDay(10), new BigDecimal("1000"), new BigDecimal("180"), null);
        VatReturnDto jan = vatReturnService.file(vatReturnService.open(open(m1)).uid(),
                new FileVatReturnRequest("TRA-JAN", m2.atDay(15)));
        VatReturnDto feb = vatReturnService.file(vatReturnService.open(open(m2)).uid(),
                new FileVatReturnRequest("TRA-FEB", m3.atDay(15)));
        // Make February a return filed by the old code (no carry marker), two days after January —
        // with a January bill entered between the two filings: the old February never took it, so
        // no return has it.
        jdbc.update("UPDATE vat_returns SET filed_at = filed_at + interval '2 days' WHERE uid = ?",
                feb.uid());
        jdbc.update("UPDATE audit_logs SET detail = detail - '" + VatPriorPeriodQuery.MARKER + "'"
                + " WHERE target_type = 'vat_returns' AND target_id = ?", feb.id());
        postedBill(m1.atDay(25), new BigDecimal("500"), new BigDecimal("90"),
                Instant.now().plus(1, ChronoUnit.DAYS));
        assertThat(jan.status()).isNotNull();

        assertThat(priorPeriod.forReturn(feb.uid()).carried())
                .as("an old filed return carried nothing").isFalse();
        VatReturnDto mar = vatReturnService.open(open(m3));
        assertThat(mar.inputVat()).as("not added: it may already have been adjusted by hand")
                .isEqualByComparingTo("0");
        VatPriorPeriodDto marPrior = priorPeriod.forReturn(mar.uid());
        assertThat(marPrior.lines()).isEmpty();
        assertThat(marPrior.notCarried()).singleElement().satisfies(l -> {
            assertThat(l.originalDate()).isEqualTo(m1.atDay(25));
            assertThat(l.vat()).isEqualByComparingTo("90");
        });
    }

    // -------------------------------------------------------------------------

    private OpenVatReturnRequest open(YearMonth m) {
        return new OpenVatReturnRequest(companyUid, m.getYear(), m.getMonthValue());
    }

    private void asRoot() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "vatpp_root", true, company.getId(), branch.getId(), null));
    }

    /**
     * A MATCHED bill row plus the journal bill-match posts (DR Purchases + DR 1400 / CR AP, dated
     * on the bill date). {@code matchedAt} null = matched now. Returns our bill number.
     */
    private String postedBill(LocalDate billDate, BigDecimal net, BigDecimal vat, Instant matchedAt) {
        BigDecimal gross = net.add(vat);
        int k = SEQ.incrementAndGet();
        String billNumber = "VPP-BILL-" + k;
        jdbc.update("""
                INSERT INTO supplier_bills (uid, company_id, branch_id, supplier_id, bill_number,
                    supplier_invoice_no, source, bill_date, due_date, net_amount, vat_amount,
                    gross_amount, outstanding_amount, currency, status, fx_rate, base_gross_amount,
                    matched_at)
                VALUES (?, ?, ?, ?, ?, ?, 'BILL', ?, ?, ?, ?, ?, ?, 'TZS', 'MATCHED', 1, ?, ?)
                """,
                String.format("VPP%023d", k), company.getId(), branch.getId(), supplierId,
                billNumber, "VPP-INV-" + k, billDate, billDate.plusDays(30),
                net, vat, gross, gross, gross,
                Timestamp.from(matchedAt != null ? matchedAt : Instant.now()));
        Long cid = company.getId();
        tx.executeWithoutResult(st -> glPosting.post(new JournalEntryDraft(cid, branch.getId(),
                billDate, "Bill " + billNumber, JournalSourceType.AP_BILL, billNumber, null, rootId,
                List.of(
                        new LineDraft(glConfig.resolve(cid, GlConfigKey.PURCHASES).getId(),
                                net, BigDecimal.ZERO, "TZS", "net"),
                        new LineDraft(glConfig.resolve(cid, GlConfigKey.VAT_INPUT).getId(),
                                vat, BigDecimal.ZERO, "TZS", "vat"),
                        new LineDraft(glConfig.resolve(cid, GlConfigKey.ACCOUNTS_PAYABLE).getId(),
                                BigDecimal.ZERO, gross, "TZS", "ap")))));
        return billNumber;
    }

    /** An OPENING_BALANCE journal: DR VAT Payable / CR Sales revenue — no VAT document behind it. */
    private void manualVatPayableDebit(LocalDate date, BigDecimal amount) {
        Long cid = company.getId();
        tx.executeWithoutResult(st -> glPosting.post(new JournalEntryDraft(cid, branch.getId(),
                date, "Opening VAT balance", JournalSourceType.OPENING_BALANCE, null, null, rootId, List.of(
                        new LineDraft(glConfig.resolve(cid, GlConfigKey.VAT_PAYABLE).getId(),
                                amount, BigDecimal.ZERO, "TZS", "reclass"),
                        new LineDraft(glConfig.resolve(cid, GlConfigKey.SALES_REVENUE).getId(),
                                BigDecimal.ZERO, amount, "TZS", "reclass")))));
    }

    /** All-time debit-minus-credit on an account code. */
    private BigDecimal balance(String code) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(jl.debit_amount - jl.credit_amount), 0)
                FROM journal_lines jl JOIN chart_of_accounts a ON a.id = jl.account_id
                WHERE jl.company_id = ? AND a.account_code = ?
                """, BigDecimal.class, company.getId(), code);
    }
}
