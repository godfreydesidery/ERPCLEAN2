package com.erp.modules.approvals;

import static com.erp.support.TenantFixtures.inOrganisation;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.api.PendingOperationController;
import com.erp.modules.ap.domain.dto.PaySingleBillRequest;
import com.erp.modules.ap.domain.dto.PaymentRunRequest;
import com.erp.modules.ap.domain.dto.SetApOpeningBalanceRequest;
import com.erp.modules.ap.service.ApGlSeeder;
import com.erp.modules.ap.service.ApOpeningBalanceService;
import com.erp.modules.ap.service.ApPaymentService;
import com.erp.modules.approvals.domain.dto.CreateApprovalPolicyRequest;
import com.erp.modules.approvals.domain.dto.DecideRequest;
import com.erp.modules.approvals.domain.dto.PendingOperationDto;
import com.erp.modules.approvals.domain.dto.PolicyStepInputDto;
import com.erp.modules.approvals.domain.dto.SubmitPendingOperationRequest;
import com.erp.modules.approvals.domain.enums.ApprovalRequestStatus;
import com.erp.modules.approvals.domain.enums.DecisionAction;
import com.erp.modules.approvals.domain.enums.PendingOperationStatus;
import com.erp.modules.approvals.domain.enums.PendingOperationType;
import com.erp.modules.approvals.domain.enums.PolicyBranchScope;
import com.erp.modules.approvals.service.ApprovalDecisionService;
import com.erp.modules.approvals.service.ApprovalPolicyService;
import com.erp.modules.approvals.service.PendingOperationService;
import com.erp.modules.cashbank.service.CashBankSeeder;
import com.erp.modules.gl.domain.dto.PostJournalLineRequest;
import com.erp.modules.gl.domain.dto.PostJournalRequest;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.gl.service.JournalService;
import com.erp.modules.iam.domain.dto.GrantRoleRequest;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.domain.entity.Role;
import com.erp.modules.iam.domain.entity.UserBranch;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.iam.repository.RoleRepository;
import com.erp.platform.security.PermissionResolver;
import com.erp.modules.iam.repository.UserBranchRepository;
import com.erp.modules.iam.service.UserRoleService;
import com.erp.modules.parties.domain.dto.CreateSupplierRequest;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.domain.enums.SupplierKind;
import com.erp.modules.parties.service.SupplierService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.PermissionChecks;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;

/**
 * ADR-0084 B-1: a supplier payment, a payment run and a manual journal wait for a second person
 * once the company has a policy for them, post once, and are untouched where there is no policy.
 * Everyone here is a normal user: root would hide a missing permission check.
 */
class PendingOperationIT extends PostgresIntegrationTest {

    private static final BigDecimal AMOUNT = new BigDecimal("1000");

    @Autowired private PendingOperationService operations;
    @Autowired private PendingOperationController controller;
    @Autowired private ApprovalPolicyService policies;
    @Autowired private ApprovalDecisionService decisions;
    @Autowired private ApPaymentService payments;
    @Autowired private JournalService journals;
    @Autowired private ApOpeningBalanceService openingBalances;
    @Autowired private SupplierService suppliers;
    @Autowired private ApGlSeeder apGlSeeder;
    @Autowired private CashBankSeeder cashBankSeeder;
    @Autowired private ChartOfAccountService chartOfAccounts;
    @Autowired private FiscalCalendarService fiscalCalendar;
    @Autowired private GlConfigService glConfig;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private RoleRepository roles;
    @Autowired private UserRoleService userRoles;
    @Autowired private UserBranchRepository userBranches;
    @Autowired private PermissionResolver permissions;
    @Autowired private PermissionChecks perm;
    @Autowired private CompanyCalendar calendar;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private IamTestData testData;

    private Organisation org;
    private Company company;
    private Branch branch;
    private AppUser root;
    private AppUser maker;
    private AppUser approver;
    private AppUser colleague;
    private String supplierUid;
    private String billUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        org     = organisations.save(new Organisation("Pending Org"));
        company = companies.save(new Company(org, "PEND", "Pending Co"));
        branch  = branches.save(new Branch(company, "PEND1", "Pending Branch"));
        root = new AppUser("pend_root", "x", "Pending Root");
        root.setRoot(true);
        root = users.save(inOrganisation(root, org.getId()));
        signIn(root);

        chartOfAccounts.seedDefaults(company.getId());
        fiscalCalendar.seedCurrentYear(company.getId());
        glConfig.seedDefaults(company.getId());
        apGlSeeder.seedDefaults(company.getId());
        cashBankSeeder.seedDefaults(company.getId());

        role("PAY_CLERK", "AP.PAYMENT.RUN", "GL.POST");
        role("PAY_APPROVER", "APPROVALS.DECIDE");
        maker     = user("maker", "PAY_CLERK");
        colleague = user("colleague", "PAY_CLERK");
        approver  = user("approver", "PAY_APPROVER");

        supplierUid = suppliers.create(new CreateSupplierRequest(
                company.getId(), PartyType.INDIVIDUAL, "Pending Supplier",
                null, null, null, null, null, null, null, null, null, null, null, null,
                SupplierKind.GOODS, null, null)).uid();
        billUid = newBill("OB-1");
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @ParameterizedTest
    @EnumSource(PendingOperationType.class)
    void withoutAPolicy_nothingChanges(PendingOperationType type) {
        signIn(maker);
        assertThat(operations.isRequired(type, AMOUNT, branch.getUid())).isFalse();
        assertThatThrownBy(() -> submit(type))
                .isInstanceOf(ConflictException.class).hasMessageContaining("does not need approval");

        postDirectly(type, AMOUNT);

        assertThat(posted(type)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pending_operations", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM approval_requests", Long.class)).isZero();
    }

    @ParameterizedTest
    @EnumSource(PendingOperationType.class)
    void withAPolicy_aDirectPostIsRefused_evenForRoot(PendingOperationType type) {
        policy(type, BigDecimal.ZERO, null);
        for (AppUser user : List.of(maker, root)) {
            signIn(user);
            assertThat(operations.isRequired(type, AMOUNT, null)).isTrue();
            assertThatThrownBy(() -> postDirectly(type, AMOUNT))
                    .isInstanceOf(ConflictException.class).hasMessageContaining("needs approval");
        }
        assertThat(posted(type)).isZero();
    }

    @ParameterizedTest
    @EnumSource(PendingOperationType.class)
    void anAmountUnderThePolicy_isPostedDirectly(PendingOperationType type) {
        policy(type, new BigDecimal("1000"), null);
        signIn(maker);
        assertThat(operations.isRequired(type, new BigDecimal("999"), null)).isFalse();
        postDirectly(type, new BigDecimal("999"));
        assertThat(posted(type)).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(PendingOperationType.class)
    void approvedBySomeoneElse_isPostedOnce(PendingOperationType type) {
        policy(type, BigDecimal.ZERO, null);
        signIn(maker);
        PendingOperationDto op = submit(type);
        assertThat(op.status()).isEqualTo(PendingOperationStatus.PENDING);
        assertThat(op.approvalStatus()).isEqualTo(ApprovalRequestStatus.PENDING);
        assertThat(op.createdByName()).isEqualTo("maker");
        assertThat(op.amount()).isEqualByComparingTo(AMOUNT);
        assertThat(op.summary()).isNotBlank();
        assertThat(op.payload().get("companyUid").asText()).isEqualTo(company.getUid());

        assertThatThrownBy(() -> operations.post(op.uid()))
                .isInstanceOf(ConflictException.class).hasMessageContaining("not been approved");
        assertThatThrownBy(() -> decide(maker, op, DecisionAction.APPROVE)).isInstanceOf(RuntimeException.class);
        assertThat(posted(type)).isZero();

        decide(approver, op, DecisionAction.APPROVE);
        signIn(colleague);
        PendingOperationDto done = operations.post(op.uid());
        assertThat(done.status()).isEqualTo(PendingOperationStatus.POSTED);
        assertThat(done.postedUid()).isNotBlank();
        assertThat(done.postedByName()).isEqualTo("colleague");

        signIn(maker);
        PendingOperationDto again = operations.post(op.uid());
        assertThat(again.postedUid()).isEqualTo(done.postedUid());
        assertThat(again.postedByName()).isEqualTo("colleague");
        assertThat(posted(type)).isEqualTo(1);
        assertThatThrownBy(() -> operations.cancel(op.uid()))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already been posted");
    }

    @ParameterizedTest
    @EnumSource(PendingOperationType.class)
    void twoPeoplePressingPostTogether_getTheSameResult(PendingOperationType type) throws Exception {
        policy(type, BigDecimal.ZERO, null);
        signIn(maker);
        PendingOperationDto op = submit(type);
        decide(approver, op, DecisionAction.APPROVE);

        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<PendingOperationDto>> results = new ArrayList<>();
            for (AppUser user : List.of(maker, colleague)) {
                Callable<PendingOperationDto> press = () -> {
                    signIn(user);
                    try {
                        start.await();
                        return operations.post(op.uid());
                    } finally {
                        RequestContext.clear();
                    }
                };
                results.add(pool.submit(press));
            }
            assertThat(results.get(0).get().postedUid()).isNotBlank()
                    .isEqualTo(results.get(1).get().postedUid());
        } finally {
            pool.shutdownNow();
        }
        assertThat(posted(type)).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(PendingOperationType.class)
    void rejected_isClosed_andCannotBePosted(PendingOperationType type) {
        policy(type, BigDecimal.ZERO, null);
        signIn(maker);
        PendingOperationDto op = submit(type);
        decide(approver, op, DecisionAction.REJECT);

        signIn(maker);
        PendingOperationDto closed = operations.getByUid(op.uid());
        assertThat(closed.status()).isEqualTo(PendingOperationStatus.REJECTED);
        assertThat(closed.approvalStatus()).isEqualTo(ApprovalRequestStatus.REJECTED);
        assertThatThrownBy(() -> operations.post(op.uid()))
                .isInstanceOf(ConflictException.class).hasMessageContaining("rejected");
        assertThat(posted(type)).isZero();
    }

    @ParameterizedTest
    @EnumSource(PendingOperationType.class)
    void onlyTheMakerCancels_beforeOrAfterApproval(PendingOperationType type) {
        policy(type, BigDecimal.ZERO, null);
        signIn(maker);
        PendingOperationDto waiting = submit(type);
        PendingOperationDto approved = submit(type);
        decide(approver, approved, DecisionAction.APPROVE);

        signIn(colleague);
        assertThatThrownBy(() -> operations.cancel(waiting.uid())).isInstanceOf(ConflictException.class);

        signIn(maker);
        PendingOperationDto cancelled = operations.cancel(waiting.uid());
        assertThat(cancelled.status()).isEqualTo(PendingOperationStatus.CANCELLED);
        assertThat(cancelled.approvalStatus()).isEqualTo(ApprovalRequestStatus.RECALLED);
        assertThat(operations.cancel(approved.uid()).status()).isEqualTo(PendingOperationStatus.CANCELLED);
        assertThatThrownBy(() -> operations.post(approved.uid()))
                .isInstanceOf(ConflictException.class).hasMessageContaining("cancelled");
        assertThat(posted(type)).isZero();
    }

    @ParameterizedTest
    @EnumSource(PendingOperationType.class)
    void postingChecksEverythingAgain(PendingOperationType type) {
        policy(type, new BigDecimal("600"), null);
        signIn(maker);
        PendingOperationDto op = submit(type);
        decide(approver, op, DecisionAction.APPROVE);

        if (type == PendingOperationType.MANUAL_JOURNAL) {
            signIn(root);
            var period = fiscalCalendar.listPeriods(company.getId()).stream()
                    .filter(p -> !today().isBefore(p.startDate()) && !today().isAfter(p.endDate()))
                    .findFirst().orElseThrow();
            fiscalCalendar.closePeriod(period.uid());
        } else {
            // Half the bill is paid in the meantime, so the approved 1,000 is now too much.
            postDirectly(PendingOperationType.SUPPLIER_PAYMENT, new BigDecimal("500"));
        }
        long before = posted(type);

        signIn(maker);
        assertThatThrownBy(() -> operations.post(op.uid())).isInstanceOf(RuntimeException.class);
        assertThat(posted(type)).isEqualTo(before);
        assertThat(operations.getByUid(op.uid()).status()).isEqualTo(PendingOperationStatus.PENDING);
    }

    @ParameterizedTest
    @EnumSource(PendingOperationType.class)
    void badDetailsAreRefusedAtSubmit_notAfterApproval(PendingOperationType type) {
        policy(type, BigDecimal.ZERO, null);
        signIn(maker);
        assertThatThrownBy(() -> operations.submit(
                new SubmitPendingOperationRequest(type, json.createObjectNode().put("companyUid", ""))))
                .isInstanceOf(IllegalArgumentException.class);
        var garbage = json.createObjectNode().put("postingDate", "nonsense").put("paymentDate", "nonsense");
        assertThatThrownBy(() -> operations.submit(new SubmitPendingOperationRequest(type, garbage)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("Date").hasMessageNotContaining("java");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pending_operations", Long.class)).isZero();
    }

    @ParameterizedTest
    @EnumSource(PendingOperationType.class)
    void anotherCompanySeesNothing(PendingOperationType type) {
        policy(type, BigDecimal.ZERO, null);
        signIn(maker);
        PendingOperationDto op = submit(type);
        decide(approver, op, DecisionAction.APPROVE);

        Organisation otherOrg = organisations.save(new Organisation("Other Org"));
        Company other = companies.save(new Company(otherOrg, "OTHR", "Other Co"));
        Branch otherBranch = branches.save(new Branch(other, "OTHR1", "Other Branch"));
        AppUser stranger = users.save(inOrganisation(new AppUser("stranger", "x", "stranger"), otherOrg.getId()));
        signIn(root);
        testData.seedMembership(stranger.getUid(), other.getUid());
        jdbc.update("INSERT INTO user_role (uid, granted_by, user_id, role_id, company_id, branch_id)"
                        + " SELECT 'STRANGERGRANT', 1, ?, id, ?, ? FROM roles WHERE code = 'PAY_CLERK'",
                stranger.getId(), other.getId(), otherBranch.getId());
        permissions.invalidate();
        RequestContext.set(new RequestContext.Principal(stranger.getId(), "stranger", false,
                other.getId(), otherBranch.getId(), null, otherOrg.getId()));

        assertThat(perm.has("GL.POST")).as("the stranger can do this at home").isTrue();
        assertThat(perm.scoped(op.uid(), "pendingoperation", "GL.POST")).isFalse();
        assertThatThrownBy(() -> operations.getByUid(op.uid())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> operations.post(op.uid())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> operations.cancel(op.uid())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> operations.list(company.getId(), null, null, PageRequest.of(0, 10)))
                .isInstanceOf(RuntimeException.class);
        assertThat(operations.list(other.getId(), null, null, PageRequest.of(0, 10))).isEmpty();
        assertThatThrownBy(() -> submit(type)).isInstanceOf(RuntimeException.class);
        assertThat(posted(type)).isZero();
    }

    @Test
    void eachDocumentNeedsItsOwnPermission() {
        policy(PendingOperationType.SUPPLIER_PAYMENT, BigDecimal.ZERO, null);
        policy(PendingOperationType.MANUAL_JOURNAL, BigDecimal.ZERO, null);
        role("JOURNAL_ONLY", "GL.POST");
        AppUser bookkeeper = user("bookkeeper", "JOURNAL_ONLY");
        signIn(maker);
        PendingOperationDto payment = submit(PendingOperationType.SUPPLIER_PAYMENT);
        PendingOperationDto journal = submit(PendingOperationType.MANUAL_JOURNAL);
        decide(approver, payment, DecisionAction.APPROVE);

        signIn(bookkeeper);
        assertThat(perm.scoped(journal.uid(), "pendingoperation", "GL.POST")).isTrue();
        assertThatThrownBy(() -> operations.post(payment.uid())).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> operations.getByUid(payment.uid())).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> submit(PendingOperationType.SUPPLIER_PAYMENT))
                .isInstanceOf(ForbiddenException.class);
        assertThat(operations.list(company.getId(), PendingOperationStatus.PENDING, null,
                PageRequest.of(0, 10)).map(PendingOperationDto::uid)).containsExactly(journal.uid());
        assertThatThrownBy(() -> operations.list(company.getId(), null,
                PendingOperationType.SUPPLIER_PAYMENT, PageRequest.of(0, 10)))
                .isInstanceOf(ForbiddenException.class);
    }

    @ParameterizedTest
    @EnumSource(PendingOperationType.class)
    void anApproverOpensTheEntry_butOnlyReadsIt_andOnlyInTheirBranch(PendingOperationType type) {
        policy(type, BigDecimal.ZERO, null);
        signIn(maker);
        PendingOperationDto op = submit(type);

        signIn(approver);
        assertThat(perm.has("AP.PAYMENT.RUN") || perm.has("GL.POST")).isFalse();
        assertThat(controller.getByUid(op.uid()).payload().get("companyUid")).isEqualTo(op.payload().get("companyUid"));
        assertThatThrownBy(() -> controller.post(op.uid())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> controller.cancel(op.uid())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> controller.list(company.getId(), null, null, PageRequest.of(0, 10)))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> controller.submit(new SubmitPendingOperationRequest(type,
                json.valueToTree(request(type, AMOUNT))))).isInstanceOf(AccessDeniedException.class);

        branch = branches.save(new Branch(company, "PEND3", "Third Branch"));
        AppUser elsewhere = user("elsewhere", "PAY_APPROVER");
        signIn(elsewhere);
        assertThatThrownBy(() -> controller.getByUid(op.uid())).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aPolicyOfTheBillsBranch_cannotBeAvoidedByPayingFromAnother() {
        Branch second = branches.save(new Branch(company, "PEND2", "Second Branch"));
        policy(PendingOperationType.SUPPLIER_PAYMENT, BigDecimal.ZERO, branch.getUid());
        signIn(root);
        RequestContext.set(new RequestContext.Principal(root.getId(), "pend_root", true,
                company.getId(), second.getId(), null, org.getId()));

        assertThatThrownBy(() -> postDirectly(PendingOperationType.SUPPLIER_PAYMENT, AMOUNT))
                .isInstanceOf(ConflictException.class).hasMessageContaining("needs approval");
        assertThat(submit(PendingOperationType.SUPPLIER_PAYMENT).approvalStatus())
                .isEqualTo(ApprovalRequestStatus.PENDING);
    }

    @Test
    void aRunPaysOnlyTheBillsTheApproverSaw() {
        policy(PendingOperationType.SUPPLIER_PAYMENT, BigDecimal.ZERO, null);
        signIn(maker);
        PendingOperationDto op = operations.submit(new SubmitPendingOperationRequest(
                PendingOperationType.PAYMENT_RUN, json.valueToTree(new PaymentRunRequest(company.getUid(),
                        supplierUid, today().plusDays(60), today(), "CASH", null, null))));
        signIn(root);
        String later = newBill("OB-2");
        decide(approver, op, DecisionAction.APPROVE);

        signIn(maker);
        operations.post(op.uid());

        assertThat(outstanding(billUid)).isEqualByComparingTo("0");
        assertThat(outstanding(later)).isEqualByComparingTo(AMOUNT);
    }

    @Test
    void aJournalPolicy_stopsPeople_neverTheSystem() {
        signIn(maker);
        postDirectly(PendingOperationType.MANUAL_JOURNAL, AMOUNT);
        String entryUid = jdbc.queryForObject(
                "SELECT uid FROM journal_entries WHERE source_type = 'MANUAL'", String.class);
        policy(PendingOperationType.MANUAL_JOURNAL, BigDecimal.ZERO, null);

        signIn(maker);
        assertThatThrownBy(() -> journals.postManualReversal(entryUid, today(), "wrong"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("approval");
        assertThat(posted(PendingOperationType.MANUAL_JOURNAL)).isEqualTo(1);

        // An opening balance and a payment write their own journals, whatever the policy says.
        long before = jdbc.queryForObject("SELECT COUNT(*) FROM journal_entries", Long.class);
        signIn(root);
        newBill("OB-3");
        signIn(maker);
        postDirectly(PendingOperationType.SUPPLIER_PAYMENT, AMOUNT);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM journal_entries", Long.class))
                .isEqualTo(before + 2);
    }

    // ------------------------------------------------------------------

    private PendingOperationDto submit(PendingOperationType type) {
        return operations.submit(new SubmitPendingOperationRequest(type,
                json.valueToTree(request(type, AMOUNT))));
    }

    private void postDirectly(PendingOperationType type, BigDecimal amount) {
        Object request = request(type, amount);
        switch (type) {
            case SUPPLIER_PAYMENT -> payments.paySingle((PaySingleBillRequest) request);
            case PAYMENT_RUN -> payments.paymentRun((PaymentRunRequest) request);
            case MANUAL_JOURNAL -> journals.postManual((PostJournalRequest) request);
        }
    }

    private Object request(PendingOperationType type, BigDecimal amount) {
        return switch (type) {
            case SUPPLIER_PAYMENT -> new PaySingleBillRequest(company.getUid(), billUid, amount,
                    today(), "CASH", null);
            case PAYMENT_RUN -> new PaymentRunRequest(company.getUid(), supplierUid, today().plusDays(60),
                    today(), "CASH", null, List.of(billUid), null, null, null,
                    java.util.Map.of(billUid, amount));
            case MANUAL_JOURNAL -> {
                List<String> accounts = jdbc.queryForList("SELECT uid FROM chart_of_accounts"
                        + " WHERE company_id = ? AND allow_manual_posting AND account_type = 'EXPENSE'"
                        + " ORDER BY account_code LIMIT 2", String.class, company.getId());
                yield new PostJournalRequest(company.getUid(), today(), "Move a cost", null, null,
                        List.of(new PostJournalLineRequest(accounts.get(0), amount, null, null),
                                new PostJournalLineRequest(accounts.get(1), null, amount, null)), null);
            }
        };
    }

    /** Payments and runs both leave a row in ap_payments. */
    private long posted(PendingOperationType type) {
        return jdbc.queryForObject(type == PendingOperationType.MANUAL_JOURNAL
                ? "SELECT COUNT(*) FROM journal_entries WHERE source_type = 'MANUAL'"
                : "SELECT COUNT(*) FROM ap_payments", Long.class);
    }

    private void decide(AppUser user, PendingOperationDto op, DecisionAction action) {
        signIn(user);
        decisions.decide(op.approvalRequestUid(), new DecideRequest(action, "checked"));
    }

    private void policy(PendingOperationType type, BigDecimal from, String branchUid) {
        signIn(root);
        policies.create(new CreateApprovalPolicyRequest(company.getId(), type.policyType(), type + " policy",
                branchUid == null ? PolicyBranchScope.COMPANY_WIDE : PolicyBranchScope.BRANCH, branchUid,
                from, null, null, List.of(new PolicyStepInputDto(1, "PAY_APPROVER"))));
    }

    private String newBill(String ref) {
        return openingBalances.setOpeningBalance(new SetApOpeningBalanceRequest(company.getUid(),
                supplierUid, AMOUNT, "TZS", today(), today().plusDays(30), ref)).uid();
    }

    private BigDecimal outstanding(String uid) {
        return jdbc.queryForObject("SELECT outstanding_amount FROM supplier_bills WHERE uid = ?",
                BigDecimal.class, uid);
    }

    private void role(String code, String... permissionCodes) {
        Role role = roles.save(new Role(code, code));
        for (String permission : permissionCodes) {
            assertThat(jdbc.update("INSERT INTO role_permission (role_id, permission_id)"
                    + " SELECT ?, id FROM permissions WHERE code = ?", role.getId(), permission)).isEqualTo(1);
        }
    }

    private AppUser user(String name, String roleCode) {
        AppUser user = users.save(inOrganisation(new AppUser(name, "x", name), org.getId()));
        signIn(root);
        testData.seedMembership(user.getUid(), company.getUid());
        UserBranch home = new UserBranch(user.getId(), branch, root.getId());
        home.markDefault();
        userBranches.save(home);
        userRoles.grant(new GrantRoleRequest(user.getUid(),
                roles.findAll().stream().filter(r -> r.getCode().equals(roleCode)).findFirst().orElseThrow()
                        .getUid(), company.getUid(), branch.getUid()));
        permissions.invalidate();
        return user;
    }

    private void signIn(AppUser user) {
        RequestContext.set(new RequestContext.Principal(user.getId(), user.getUsername(), user.isRoot(),
                company.getId(), branch.getId(), null, org.getId()));
    }

    private LocalDate today() {
        return calendar.today(company.getId());
    }
}
