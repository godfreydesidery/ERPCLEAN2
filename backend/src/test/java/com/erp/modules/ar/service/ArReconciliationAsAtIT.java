package com.erp.modules.ar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.erp.modules.ap.domain.dto.ApReconciliationDto;
import com.erp.modules.ap.service.ApReconciliationAsAtQuery;
import com.erp.modules.ar.domain.dto.ArCreditNoteDto;
import com.erp.modules.ar.domain.dto.ArReceiptDto;
import com.erp.modules.ar.domain.dto.ArReconciliationDto;
import com.erp.modules.ar.domain.dto.RaiseCreditNoteRequest;
import com.erp.modules.ar.domain.dto.RecordReceiptRequest;
import com.erp.modules.ar.domain.dto.RefundCustomerRequest;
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
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * G-59: the AR (and AP) control reconciliation as at a date, against a real database — the
 * sub-ledger rolled back past receipts, credit notes and refunds dated after the as-at date agrees
 * with the AR control account's closing balance at that date, and the as-at figure for today is
 * the current-state reconciliation's figure.
 */
class ArReconciliationAsAtIT extends PostgresIntegrationTest {

    @Autowired private ArReconciliationAsAtQuery asAtQuery;
    @Autowired private ArReconciliationQuery currentQuery;
    @Autowired private ApReconciliationAsAtQuery apAsAtQuery;
    @Autowired private ArReceiptService receiptService;
    @Autowired private ArCreditNoteService creditNoteService;
    @Autowired private ArRefundService refundService;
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
    private String companyUid;
    private String customerUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        Organisation org = organisations.save(new Organisation("AsAt IT Org"));
        company = companies.save(new Company(org, "ASAT", "AsAt IT Co"));
        branch = branches.save(new Branch(company, "ASAT1", "AsAt IT Branch"));
        companyUid = company.getUid();
        AppUser root = new AppUser("asat_root", passwordEncoder.encode("Root1234!"), "AsAt Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        rootId = users.save(root).getId();
        setContext();

        customerUid = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "As At Hotel",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT, null, null, null)).uid();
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
    void subLedgerAsAtAPastDate_matchesTheControlAccountAtThatDate() {
        LocalDate today = calendar.today(company.getId());
        LocalDate yesterday = today.minusDays(1);
        LocalDate before = today.minusDays(2);
        assumeTrue(before.getYear() == today.getYear(), "needs three days of the seeded year");

        // Yesterday: 1,000 received on account. Today: a 200 credit note, 300 more received and
        // 400 of yesterday's money refunded.
        ArReceiptDto deposit = receiptService.recordAndAllocate(new RecordReceiptRequest(
                companyUid, customerUid, new BigDecimal("1000"), "TZS", yesterday, "CASH",
                null, List.of()));
        ArCreditNoteDto note = creditNoteService.raise(new RaiseCreditNoteRequest(
                companyUid, customerUid, null, today, new BigDecimal("200"),
                BigDecimal.ZERO, "TZS", "Price allowance"));
        assertThat(note.unappliedAmount()).isEqualByComparingTo("200");
        receiptService.recordAndAllocate(new RecordReceiptRequest(
                companyUid, customerUid, new BigDecimal("300"), "TZS", today, "CASH",
                null, List.of()));
        refundService.refund(new RefundCustomerRequest(RefundCustomerRequest.RECEIPT,
                deposit.uid(), new BigDecimal("400"), today, null, "Part refund"));

        ArReconciliationDto atBefore = asAtQuery.reconcile(company.getId(), before);
        assertThat(atBefore.asAt()).isEqualTo(before);
        assertThat(atBefore.subLedgerTotal()).isEqualByComparingTo("0");
        assertThat(atBefore.glControlBalance()).isEqualByComparingTo("0");

        ArReconciliationDto atYesterday = asAtQuery.reconcile(company.getId(), yesterday);
        assertThat(atYesterday.subLedgerTotal()).isEqualByComparingTo("-1000");
        assertThat(atYesterday.glControlBalance()).isEqualByComparingTo("-1000");
        assertThat(atYesterday.difference()).isEqualByComparingTo("0");

        ArReconciliationDto atToday = asAtQuery.reconcile(company.getId(), null);
        assertThat(atToday.asAt()).isEqualTo(today);
        assertThat(atToday.subLedgerTotal()).isEqualByComparingTo("-1100");
        assertThat(atToday.glControlBalance()).isEqualByComparingTo("-1100");
        assertThat(atToday.difference()).isEqualByComparingTo("0");

        ArReconciliationDto current = currentQuery.reconcile(company.getId());
        assertThat(atToday.subLedgerTotal()).isEqualByComparingTo(current.subLedgerTotal());
        assertThat(atToday.glControlBalance()).isEqualByComparingTo(current.glControlBalance());
    }

    @Test
    void apAsAtRunsOnAnEmptyLedger() {
        ApReconciliationDto ap = apAsAtQuery.reconcile(company.getId(),
                calendar.today(company.getId()).minusDays(1));
        assertThat(ap.subLedgerTotal()).isEqualByComparingTo("0");
        assertThat(ap.glControlBalance()).isEqualByComparingTo("0");
        assertThat(ap.difference()).isEqualByComparingTo("0");
        assertThat(ap.currency()).isNotBlank();
    }

    private void setContext() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "asat_root", true, company.getId(), branch.getId(), null));
    }
}
