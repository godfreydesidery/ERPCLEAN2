package com.erp.modules.sales.service;

import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDraft.LineDraft;
import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingSafeInvoker;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.service.StepUpAuthService;
import com.erp.modules.iam.service.UserLookupService;
import com.erp.modules.sales.domain.dto.AuthorisedReadRequest;
import com.erp.modules.sales.domain.dto.CloseSessionRequest;
import com.erp.modules.sales.domain.dto.LastTillCountDto;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PayoutSubtotalDto;
import com.erp.modules.sales.domain.dto.PosExpenseRequest;
import com.erp.modules.sales.domain.dto.PosPayoutDto;
import com.erp.modules.sales.domain.dto.PosPayoutRequest;
import com.erp.modules.sales.domain.dto.PosSessionCountDto;
import com.erp.modules.sales.domain.dto.PosSessionDto;
import com.erp.modules.sales.domain.dto.PosTopUpDto;
import com.erp.modules.sales.domain.dto.ReconcileSessionRequest;
import com.erp.modules.sales.domain.dto.SafeCashRequest;
import com.erp.modules.sales.domain.dto.TenderSubtotalDto;
import com.erp.modules.sales.domain.dto.TillExpenseCategoryTotalDto;
import com.erp.modules.sales.domain.dto.TillExpenseReportDto;
import com.erp.modules.sales.domain.dto.TipBalanceDto;
import com.erp.modules.sales.domain.dto.TipPayoutRequest;
import com.erp.modules.sales.domain.dto.SessionReportDto;
import com.erp.modules.sales.domain.dto.SessionCountWarningDto;
import com.erp.modules.sales.domain.dto.SessionDepositsDto;
import com.erp.modules.sales.domain.dto.SessionVouchersDto;
import com.erp.modules.sales.domain.dto.XReadDto;
import com.erp.modules.sales.domain.dto.ZReadDto;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.sales.domain.entity.PosExpenseIdempotency;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.PosSessionPayout;
import com.erp.modules.sales.domain.enums.PosPayoutType;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.PosExpenseIdempotencyRepository;
import com.erp.modules.sales.repository.PosSessionPayoutRepository;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.PosTillRepository;
import com.erp.modules.sales.repository.SalesInvoicePaymentRepository;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.Ulid;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PosSessionServiceImpl implements PosSessionService {

    /** Payout types shown on the shift report only when the shift had one. */
    private static final java.util.Set<PosPayoutType> LISTED_ONLY_WHEN_USED = java.util.EnumSet.of(
            PosPayoutType.SAFE_DROP, PosPayoutType.TIP_PAYOUT, PosPayoutType.DEPOSIT_REFUND);

    private static final Logger log = LoggerFactory.getLogger(PosSessionServiceImpl.class);

    /** Shortest reason that can plausibly say what drawer cash was spent on (K8). */
    private static final int MIN_PAYOUT_REASON_LENGTH = 3;

    /** Shortest usable expense bucket ("PA" for parking is already thin, but it is a word). */
    private static final int MIN_EXPENSE_CATEGORY_LENGTH = 2;

    /** {@code pos_session_payouts.category} is VARCHAR(40) (V94) — refuse rather than silently cut. */
    private static final int MAX_EXPENSE_CATEGORY_LENGTH = 40;

    /** Default window of the cross-session expense report when the caller names no dates. */
    private static final int DEFAULT_EXPENSE_REPORT_DAYS = 30;

    /** Bucket for an expense row with no category — impossible through the API, visible if it happens. */
    private static final String UNCATEGORISED_EXPENSE = "Uncategorised";

    /** {@code pos_expense_idempotency.idem_key} is VARCHAR(80) (V98). */
    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 80;

    /**
     * How long an identical till expense is treated as a re-submission of the same payment rather
     * than a second, separate one (UAT finding C4).
     *
     * <p><b>Why a window and not a permanent rule.</b> Two 2,000 fares on the same shift are an
     * ordinary day in a shop, so "same session + same amount + same category + same note" can never
     * be permanently unique — it would refuse real cash movements. What is NOT ordinary is the same
     * expense arriving twice within seconds: that is a double-tapped button, a POS retry after a
     * lost response, or an offline queue flushing the same entry twice, and every one of those is a
     * single payment that must produce a single payout row and a single journal.
     *
     * <p><b>Why two minutes.</b> It has to cover the longest retry a client can plausibly make of
     * one user action — an HTTP timeout (30 s) plus a backed-off retry, or an operator giving up on
     * a spinner and pressing the button again — while staying far below any plausible gap between
     * two genuinely separate payments. Two minutes clears the first comfortably and is 30× shorter
     * than the "two identical fares an hour apart" case, which passes untouched.
     *
     * <p><b>Superseded, and now scoped to keyless callers only (V98).</b> The real fix shipped: a
     * client-supplied {@code Idempotency-Key} with a unique index
     * ({@code pos_expense_idempotency}), which closes the genuinely simultaneous pair this guard
     * never could — two transactions can both read before either commits, but only one can win the
     * insert. Where both mechanisms could speak, the key wins: a keyed retry is REPLAYED before this
     * guard is reached, and two DIFFERENT keys mean the client declared two separate payments, so
     * refusing the second on "same amount, category and note" would reject a real fare. The guard
     * therefore runs only when the request carries no key — an older POS build, for which it remains
     * the only protection against the double-tap it was written for (payout rows 17 and 18: same
     * session, 1,234 TZS, TRANSPORT, same note, 165 ms apart, two journals, 2,468 TZS in the GL for
     * 1,234 that left the drawer).
     */
    private static final Duration EXPENSE_DUPLICATE_WINDOW = Duration.ofMinutes(2);

    /** The permission that lets a caller open an X/Z-read on their own authority. */
    private static final String READ_VIEW_PERMISSION = "POS.SESSION.VIEW";

    /**
     * The authority a manager must genuinely hold to approve someone else's X/Z-read.
     *
     * <p>{@code POS.SESSION.RECONCILE} is the segregation-of-duties boundary the seed already draws:
     * BRANCH_MANAGER holds it and CASHIER deliberately does not. Reusing it means the person who may
     * approve a shift report is exactly the person who may settle the shift — no new code, no seed
     * edit, and no way for a cashier to approve their own read.
     */
    private static final String READ_APPROVAL_PERMISSION = "POS.SESSION.RECONCILE";

    /**
     * POS-05: the authority that approves a paid-out or till expense - the manager who settles the
     * till ({@code POS.SESSION.RECONCILE}: BRANCH_MANAGER holds it, CASHIER does not).
     */
    static final String PAYOUT_APPROVAL_PERMISSION = "POS.SESSION.RECONCILE";

    /** Keep the keys of drops and top-ups apart from the till expenses' own (ADR-0084). */
    private static final String SAFE_DROP_KEY = "drop:";
    private static final String TIP_PAYOUT_KEY = "tips:";
    private static final String TOP_UP_KEY    = "topup:";

    /** {@code pos_sessions.variance_reason} is VARCHAR(255) (V136). */
    private static final int MAX_VARIANCE_REASON_LENGTH = 255;

    /** Audit values for how a payout was authorised (POS-05). */
    private static final String PAYOUT_AUTH_SELF     = "SELF";
    private static final String PAYOUT_AUTH_APPROVED = "APPROVED";
    private static final String PAYOUT_AUTH_NONE     = "NONE";

    /** Who authorised a payout: how ({@code SELF}/{@code APPROVED}/{@code NONE}), and by whom. */
    private record PayoutApproval(String mode, String username, String uid) {}

    /**
     * Stands in for a cashier the IAM lookup can no longer name (account removed).
     *
     * <p>Same rule as {@code PosTillServiceImpl.UNNAMED_CASHIER}: a label is a phrase a person can
     * read, never an internal id. "Unnamed cashier" rather than that class's "Another cashier"
     * because here the session's own holder is being named, not somebody else's.
     */
    private static final String UNNAMED_CASHIER = "Unnamed cashier";

    /** Audit outcomes for an X/Z-read attempt. */
    private static final String OUTCOME_SERVED          = "SERVED";
    private static final String OUTCOME_NO_APPROVAL     = "REFUSED_NO_APPROVAL";
    private static final String OUTCOME_NOT_AUTHORISED  = "REFUSED_NOT_AUTHORISED";

    private final PosSessionRepository       sessions;
    private final PosTillRepository          tills;
    private final PosSessionPayoutRepository payouts;
    /** V98: the reserve-before-process dedup marker for till expenses. */
    private final PosExpenseIdempotencyRepository expenseIdempotency;
    private final SalesInvoiceRepository     invoices;
    private final SalesInvoicePaymentRepository tenderPayments;
    private final GLPostingSafeInvoker       glInvoker;
    private final GLConfigResolver           glConfig;
    /**
     * K8: posts a till payout in the CALLER's transaction, unlike {@link #glInvoker} whose
     * REQUIRES_NEW boundary exists for async outbox handlers. Recording drawer cash and accounting
     * for it must be one atomic act — a journal that commits while the payout row rolls back would
     * credit cash that never left the till.
     */
    private final GLPostingService           glPosting;
    private final CompanyRepository          companies;
    /**
     * Names the branch a session/X-read/Z-read belongs to (UAT, 2026-08). Read-only, and only ever
     * asked for branches of the session's OWN company.
     */
    private final BranchRepository           branches;
    /**
     * Names the cashier holding a session (UAT, 2026-08). The same collaborator
     * {@code PosTillServiceImpl} uses for {@code openSessionCashierName} — one batch lookup, never
     * a name query per row.
     */
    private final UserLookupService          userLookup;
    private final ScopeGuard                 scopeGuard;
    private final AuditService               audit;
    private final SalesDepthNumberGenerator  numberGen;
    /**
     * V97: provisions this company's till-expense account on demand. Called on the posting path so a
     * tenant that upgrades mid-shift needs no manual setup step before an expense can post.
     */
    private final TillExpenseGlSeeder        tillExpenseGl;
    /** Answers "may the CALLER open this report on their own authority?" — root short-circuits true. */
    private final PermissionResolver         permissionResolver;
    /** ADR-0074 D-2. */
    private final MobileTillGuard            mobileTillGuard;
    /**
     * Re-resolves a claimed manager approval server-side. Deliberately issues nothing: it verifies a
     * person, it does not establish a session, so an approval cannot outlive the request it rode in on.
     */
    private final StepUpAuthService          stepUpAuth;
    private final CompanyCalendar calendar;

    /**
     * ARC-08: tells the cash book that till cash moved in the GL (payout / expense / over-short),
     * in the same transaction as the journal. Setter-injected so the existing constructor (and the
     * unit tests that build this service by hand) keep working; null there means "no cash book".
     */
    private com.erp.platform.events.OutboxPublisher outbox;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setOutbox(com.erp.platform.events.OutboxPublisher outbox) {
        this.outbox = outbox;
    }

    /**
     * The Z-read's sales sections (summary, categories, departments, team members) — read-only.
     * Setter-injected like {@link #setOutbox} so the existing constructor and the hand-built unit
     * tests are unchanged; null there means the Z-read carries no breakdown (an additive field).
     */
    private ZReadBreakdownQuery zReadBreakdown;

    /**
     * G-44: debts customers paid in CASH at this till go into the same drawer as cash sales, so the
     * expected cash must include them. Setter-injected like {@link #setZReadBreakdown} so the
     * hand-built unit tests are unchanged; null there means no debt cash is counted.
     */
    private com.erp.modules.ar.service.ArReceiptService tillDebtReceipts;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setTillDebtReceipts(com.erp.modules.ar.service.ArReceiptService tillDebtReceipts) {
        this.tillDebtReceipts = tillDebtReceipts;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setZReadBreakdown(ZReadBreakdownQuery zReadBreakdown) {
        this.zReadBreakdown = zReadBreakdown;
    }

    /**
     * ADR-0084: the safe, top-ups, counts and reconcile rules. Setter-injected like the others, but
     * required: only the hand-built unit tests run without it.
     */
    private TillCashStore tillCash;

    @org.springframework.beans.factory.annotation.Autowired
    void setTillCash(TillCashStore tillCash) {
        this.tillCash = tillCash;
    }

    /** ADR-0085 A-5: waiters' tips held in the drawer. */
    private RestaurantTipStore tips;

    @org.springframework.beans.factory.annotation.Autowired
    void setTips(RestaurantTipStore tips) {
        this.tips = tips;
    }

    /** ADR-0085 C-2: booking deposits taken and used on a shift. */
    private RestaurantDepositLedger deposits;

    @org.springframework.beans.factory.annotation.Autowired
    void setDeposits(RestaurantDepositLedger deposits) {
        this.deposits = deposits;
    }

    /**
     * The Session Report's extra reads (open bills) and the reports' branch rule — setter-injected
     * for the same reason as {@link #setZReadBreakdown}: the constructor and its hand-built unit
     * tests stay unchanged.
     */
    private SessionReportQuery sessionReportQuery;
    private com.erp.platform.security.BranchReadGuard branchReadGuard;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setSessionReportQuery(SessionReportQuery sessionReportQuery) {
        this.sessionReportQuery = sessionReportQuery;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setBranchReadGuard(com.erp.platform.security.BranchReadGuard branchReadGuard) {
        this.branchReadGuard = branchReadGuard;
    }

    public PosSessionServiceImpl(PosSessionRepository sessions,
                                  PosTillRepository tills,
                                  PosSessionPayoutRepository payouts,
                                  PosExpenseIdempotencyRepository expenseIdempotency,
                                  SalesInvoiceRepository invoices,
                                  SalesInvoicePaymentRepository tenderPayments,
                                  GLPostingSafeInvoker glInvoker,
                                  GLConfigResolver glConfig,
                                  GLPostingService glPosting,
                                  CompanyRepository companies,
                                  BranchRepository branches,
                                  UserLookupService userLookup,
                                  ScopeGuard scopeGuard,
                                  AuditService audit,
                                  SalesDepthNumberGenerator numberGen,
                                  TillExpenseGlSeeder tillExpenseGl,
                                  PermissionResolver permissionResolver,
                                  StepUpAuthService stepUpAuth,
                                  CompanyCalendar calendar,
                                  MobileTillGuard mobileTillGuard) {
        this.mobileTillGuard = mobileTillGuard;
        this.sessions       = sessions;
        this.tills          = tills;
        this.payouts        = payouts;
        this.expenseIdempotency = expenseIdempotency;
        this.invoices       = invoices;
        this.tenderPayments = tenderPayments;
        this.glInvoker      = glInvoker;
        this.glConfig       = glConfig;
        this.glPosting      = glPosting;
        this.companies      = companies;
        this.branches       = branches;
        this.userLookup     = userLookup;
        this.scopeGuard     = scopeGuard;
        this.audit          = audit;
        this.numberGen      = numberGen;
        this.tillExpenseGl  = tillExpenseGl;
        this.permissionResolver = permissionResolver;
        this.stepUpAuth     = stepUpAuth;
        this.calendar       = calendar;
    }

    @Override
    public PosSessionDto openSession(OpenSessionRequest req) {
        var till = tills.findByUid(req.tillUid())
                .orElseThrow(() -> NotFoundException.of("PosTill", req.tillUid()));
        scopeGuard.assertCanActIn(RequestContext.get(), till.getCompanyId());

        // Guard: reject if till is not ACTIVE (INACTIVE/ARCHIVED tills cannot open sessions).
        if (till.getStatus() != com.erp.platform.common.domain.MasterStatus.ACTIVE) {
            // req.tillUid() intentionally not surfaced (error-hygiene rule)
            throw new ConflictException(
                    "This till is " + till.getStatus()
                            + " and cannot open a session. Activate the till first.");
        }

        // ADR-0074 D-2: only its own user opens a phone till, and only on the Mobile POS add-on.
        MobileTillGuard.Refusal refusal = mobileTillGuard.refusal(till, RequestContext.get());
        if (refusal == MobileTillGuard.Refusal.NOT_YOURS) {
            throw new ForbiddenException(refusal.message());
        }
        if (refusal != null) {
            throw new ConflictException(refusal.message());
        }

        // Enforce at-most-one-open constraint (mirrors DB partial unique index)
        if (sessions.findByPosTillIdAndStatus(till.getId(), PosSessionStatus.OPEN).isPresent()) {
            throw new ConflictException("This till already has an OPEN session.");
        }
        // ADR-0084 A-7: one shift per cashier, so one person answers for each drawer. A shift
        // opened offline is created by the sync, not here, and is never refused.
        sessions.findFirstByCompanyIdAndCashierIdAndStatus(till.getCompanyId(), actorId(),
                PosSessionStatus.OPEN).ifPresent(mine -> {
                    String name = tills.findByCompanyIdAndId(till.getCompanyId(), mine.getPosTillId())
                            .map(t -> t.getName()).orElse("another till");
                    throw new ConflictException("You already have a shift open on " + name
                            + ". Close it before you open another.");
                });

        var session = new PosSession(till.getCompanyId(), till.getBranchId(), till.getId(),
                actorId(), numberGen.nextPosSession(till.getCompanyId()),
                req.openingFloatAmount(), actorId());
        session = sessions.save(session);

        audit.record(AuditEvent.of(AuditActions.POS_SESSION_OPEN, "pos_sessions",
                session.getId(), session.getUid())
                .detail(Map.of("tillUid", req.tillUid())));
        return toDto(session);
    }

    @Override
    @Transactional(readOnly = true)
    public PosSessionDto getSessionByUid(String uid) {
        var session = requireSession(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        return toDto(session);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PosSessionDto> listSessions(Long companyId, PosSessionStatus status, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        var page = (status != null)
                ? sessions.findByCompanyIdAndStatus(companyId, status, pageable)
                : sessions.findByCompanyId(companyId, pageable);
        // Labels resolved ONCE for the whole page (UAT, 2026-08). Mapping row by row would ask IAM
        // for a cashier name and the repositories for a till and a branch per session — an N+1 that
        // grows with the page size, for what is three small lookups.
        SessionLabels labels = labelsFor(page.getContent());
        SettleView view = settleView(companyId);
        return page.map(s -> toDto(s, labels, view, null, null, null));
    }

    @Override
    public PosPayoutDto recordPayout(String sessionUid, PosPayoutRequest req) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        requireOpenLocked(session);

        // An EXPENSE is a separately-permissioned capability (POS.EXPENSE.RECORD) and must carry a
        // category, so it cannot be filed through the generic payout form — otherwise anyone who can
        // open a session could book an uncategorised "expense" this endpoint's gate never checked.
        if (req.payoutType() == PosPayoutType.EXPENSE) {
            throw new ConflictException(
                    "Record a till expense on the expense form so it can be filed under a"
                    + " category and charged to the right account.");
        }
        if (req.payoutType() == PosPayoutType.SAFE_DROP) {
            throw new ConflictException("Use Safe drop to move cash from the till to the safe.");
        }
        if (req.payoutType() == PosPayoutType.TIP_PAYOUT) {
            throw new ConflictException("Use Pay tips to give a waiter their tips.");
        }
        if (req.payoutType() == PosPayoutType.DEPOSIT_REFUND) {
            throw new ConflictException("Give a deposit back from its reservation or customer.");
        }
        // ADR-0084 A-8: a refund goes through a return, which reverses the sale, its VAT and stock.
        if (req.payoutType() == PosPayoutType.REFUND) {
            throw new ConflictException("To give a customer their money back, return the items or"
                    + " reverse the sale from Today's sales.");
        }

        String reason = requireReason(req.reason());
        PayoutApproval approval = requirePayoutAuthority(session, req.payoutType().name(), false,
                req.authorisedByUid());
        var payout = new PosSessionPayout(session.getCompanyId(), session.getBranchId(),
                session.getId(), req.payoutType(), req.amount(),
                reason, actorId());
        return savePostAndAudit(session, payout, approval);
    }

    @Override
    public PosPayoutDto recordExpense(String sessionUid, PosExpenseRequest req) {
        return recordExpense(sessionUid, null, req);
    }

    /**
     * {@inheritDoc}
     *
     * <p><b>Order of operations, and why.</b> Identity and authorisation first, then IDEMPOTENCY,
     * then the business guards — the same ordering {@code PosSaleServiceImpl.processSale} uses.
     * Whether this expense already posted must be answerable regardless of what the till has done
     * since: a replay arriving after the shift closed still gets its original payout back, because
     * refusing it would send the client round the same retry loop that created the double posting in
     * the first place.
     *
     * <p><b>What happens to the interim window guard.</b> It runs ONLY for a caller that sent no key.
     * The key wins wherever both could speak: a keyed retry is replayed above, before the guard is
     * reached, and two DIFFERENT keys mean the client deliberately declared two separate payments —
     * refusing the second on "same amount, category and note" would reject a legitimate second fare
     * that idempotency has already proved is not a duplicate. Keyless callers (an older POS build)
     * keep the guard, which is the only protection they have.
     */
    @Override
    public PosPayoutDto recordExpense(String sessionUid, String idempotencyKey,
                                       PosExpenseRequest req) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        Long companyId = session.getCompanyId();

        String key    = requireUsableKey(idempotencyKey);
        boolean keyed = key != null;

        if (keyed) {
            var claimed = expenseIdempotency.findByCompanyIdAndIdemKey(companyId, key);
            if (claimed.isPresent()) {
                return replayExpense(claimed.get());
            }
            // ON CONFLICT DO NOTHING returns 0 on a taken key, blocking first on an in-flight winner,
            // so two simultaneous duplicates can never both go on to write a payout.
            if (expenseIdempotency.tryReserve(companyId, session.getId(), key) == 0) {
                return replayExpense(expenseIdempotency
                        .findByCompanyIdAndIdemKey(companyId, key)
                        .orElseThrow(PosSessionServiceImpl::expenseInFlight));
            }
        }

        requireOpenLocked(session);
        String category = requireCategory(req.category());
        String reason   = requireReason(req.reason());
        if (!keyed) {
            rejectRepeatedExpense(session, req.amount(), category, reason);
        }
        PayoutApproval approval = requirePayoutAuthority(session, PosPayoutType.EXPENSE.name(),
                false, req.authorisedByUid());

        var payout = PosSessionPayout.expense(session.getCompanyId(), session.getBranchId(),
                session.getId(), req.amount(), category, reason, actorId());
        PosPayoutDto recorded = savePostAndAudit(session, payout, approval);

        // Stamp in the SAME transaction as the payout, so the instant this commits a concurrent
        // duplicate sees the finished answer rather than a half-claimed key.
        if (keyed) {
            expenseIdempotency.stampPayoutUid(companyId, key, recorded.uid());
        }
        return recorded;
    }

    // ---- Safe drops and float top-ups (ADR-0084 A-2, A-3) ------------------------

    @Override
    public PosPayoutDto recordSafeDrop(String sessionUid, String idempotencyKey,
                                       SafeCashRequest req) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        String key = SAFE_DROP_KEY + requireMoveKey(idempotencyKey, SAFE_DROP_KEY);
        PosSessionStatus status = tillCash.lock(session);
        String recorded = claimOrReplay(session, key);
        if (recorded != null) {
            return payouts.findByUid(recorded).map(PosSessionServiceImpl::toDto)
                    .orElseThrow(PosSessionServiceImpl::moveInFlight);
        }
        requireOpen(session, status);
        TillCashStore.Safe safe = requireSafe(session);
        PayoutApproval approval = requirePayoutAuthority(session, PosPayoutType.SAFE_DROP.name(),
                false, req.authorisedByUid());

        PosSessionPayout drop = payouts.save(PosSessionPayout.safeDrop(session.getCompanyId(),
                session.getBranchId(), session.getId(), req.amount(), blankToNull(req.note()),
                safe.id(), actorId()));
        drop.markPostedToGl(safe.glAccountId(),
                postSafeMove(session, drop.getUid(), safe, req.amount(), true));
        auditPayout(drop, approval);
        expenseIdempotency.stampPayoutUid(session.getCompanyId(), key, drop.getUid());
        return toDto(drop);
    }

    @Override
    public PosTopUpDto recordTopUp(String sessionUid, String idempotencyKey, SafeCashRequest req) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        String key = TOP_UP_KEY + requireMoveKey(idempotencyKey, TOP_UP_KEY);
        PosSessionStatus status = tillCash.lock(session);
        String recorded = claimOrReplay(session, key);
        if (recorded != null) {
            return topUp(session, recorded);
        }
        requireOpen(session, status);
        TillCashStore.Safe safe = requireSafe(session);
        PayoutApproval approval =
                requirePayoutAuthority(session, "TOP_UP", true, req.authorisedByUid());
        Long approvedBy = approval.uid() == null ? actorId()
                : userLookup.idByUid(approval.uid()).orElse(null);

        String uid = Ulid.next();
        String journalUid = postSafeMove(session, uid, safe, req.amount(), false);
        tillCash.saveTopUp(session, uid, safe, req.amount(), blankToNull(req.note()), approvedBy,
                journalUid, actorId());
        audit.record(AuditEvent.of(AuditActions.POS_SESSION_TOP_UP, "pos_sessions",
                session.getId(), session.getUid()).detail(Map.of(
                        "topUpUid", uid,
                        "amount", req.amount().toPlainString(),
                        "glEntryUid", journalUid,
                        "authorisation", approval.mode(),
                        "authorisedByUid", approval.uid() == null ? "" : approval.uid())));
        expenseIdempotency.stampPayoutUid(session.getCompanyId(), key, uid);
        return topUp(session, uid);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PosTopUpDto> listTopUps(String sessionUid) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        return tillCash.topUps(session);
    }

    // ---- Waiters' tips (ADR-0085 A-5) -----------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<TipBalanceDto> tipBalances(String sessionUid) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        return tips.balances(session.getCompanyId(), session.getBranchId());
    }

    @Override
    public PosPayoutDto payTips(String sessionUid, String idempotencyKey, TipPayoutRequest req) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        Long companyId = session.getCompanyId();
        String key = TIP_PAYOUT_KEY + requireMoveKey(idempotencyKey, TIP_PAYOUT_KEY);
        PosSessionStatus status = tillCash.lock(session);
        String recorded = claimOrReplay(session, key);
        if (recorded != null) {
            return payouts.findByUid(recorded).map(PosSessionServiceImpl::toDto)
                    .orElseThrow(PosSessionServiceImpl::moveInFlight);
        }
        requireOpen(session, status);
        Long waiterId = userLookup.idByUid(req.waiterUid())
                .orElseThrow(() -> new NotFoundException("Waiter not found."));
        PayoutApproval approval = requirePayoutAuthority(session, PosPayoutType.TIP_PAYOUT.name(),
                false, req.authorisedByUid());

        tips.lockWaiter(waiterId);
        BigDecimal unpaid = tips.unpaid(companyId, session.getBranchId(), waiterId);
        if (req.amount().compareTo(unpaid) > 0) {
            throw new ConflictException(unpaid.signum() <= 0
                    ? "This waiter has no unpaid tips in this branch."
                    : "This waiter has only " + unpaid.stripTrailingZeros().toPlainString()
                            + " in unpaid tips.");
        }
        requireInDrawer(session, req.amount(), "There is not enough cash in this till to pay these"
                + " tips. Add cash to the till first, or pay from another till.");

        PosSessionPayout payout = payouts.save(PosSessionPayout.tips(companyId,
                session.getBranchId(), session.getId(), req.amount(), "Tips", waiterId, actorId()));
        postCashOwed(session, payout, GlConfigKey.TIPS_PAYABLE,
                "Tips paid " + session.getSessionNumber(),
                "These tips could not be recorded in the accounts, so no cash was taken out. Ask your"
                        + " accountant to check the cash and tips account setup, then try again.");
        auditPayout(payout, approval);
        expenseIdempotency.stampPayoutUid(companyId, key, payout.getUid());
        return toDto(payout);
    }

    /** Refuses more than the drawer should hold, without saying what that is (POS-04). */
    private void requireInDrawer(PosSession session, BigDecimal amount, String message) {
        BigDecimal inDrawer = expectedCash(session, computeCashTenderTotal(session),
                payouts.totalPayoutsForSession(session.getId()));
        if (amount.compareTo(inDrawer) > 0) {
            throw new ConflictException(message);
        }
    }

    /** DR what was owed / CR cash, dated today, in this transaction; and the cash book is told. */
    private void postCashOwed(PosSession session, PosSessionPayout payout, GlConfigKey owedKey,
                              String what, String refusal) {
        Long companyId = session.getCompanyId();
        String journalUid;
        try {
            Long owed = glConfig.resolve(companyId, owedKey).getId();
            Long cash = glConfig.resolve(companyId, GlConfigKey.CASH).getId();
            String currency = companies.findScopedById(companyId)
                    .map(c -> c.getBaseCurrency()).orElse("TZS");
            journalUid = glPosting.post(new JournalEntryDraft(companyId, session.getBranchId(),
                    calendar.today(companyId), what, JournalSourceType.CASH_DIRECT, payout.getUid(),
                    null, actorId(), List.of(
                            new LineDraft(owed, payout.getAmount(), BigDecimal.ZERO, currency, what),
                            new LineDraft(cash, BigDecimal.ZERO, payout.getAmount(), currency,
                                    what)))).uid();
            payout.markPostedToGl(owed, journalUid);
        } catch (RuntimeException ex) {
            log.warn("{} GL posting failed for company={}: {}", what, companyId, ex.toString());
            throw new ConflictException(refusal);
        }
        publishCashMoved(session, payout.getId(), payout.getUid(),
                com.erp.modules.sales.domain.dto.PosCashMovedPayload.KIND_PAYOUT, journalUid, what);
    }

    // ---- Booking deposits (ADR-0085 C-2) ----------------------------------------------

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public PosPayoutDto payDepositBack(String sessionUid, BigDecimal amount, String reason,
                                       String approverUid) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        requireOpen(session, tillCash.lock(session));
        requireInDrawer(session, amount, "There is not enough cash in this till to give this deposit"
                + " back. Add cash to the till first, or use another till.");
        PosSessionPayout payout = payouts.save(new PosSessionPayout(session.getCompanyId(),
                session.getBranchId(), session.getId(), PosPayoutType.DEPOSIT_REFUND, amount,
                shorten(reason), actorId()));
        postCashOwed(session, payout, GlConfigKey.CUSTOMER_DEPOSITS,
                "Deposit given back " + session.getSessionNumber(),
                "This deposit could not be recorded in the accounts, so no cash was taken out. Ask"
                        + " your accountant to check the cash and customer deposits account setup,"
                        + " then try again.");
        auditPayout(payout, approverUid == null ? new PayoutApproval(PAYOUT_AUTH_SELF, null, null)
                : new PayoutApproval(PAYOUT_AUTH_APPROVED, null, approverUid));
        return toDto(payout);
    }

    private static String shorten(String reason) {
        return reason.length() <= 255 ? reason : reason.substring(0, 255);
    }

    private SessionDepositsDto depositsOf(PosSession session) {
        return deposits == null ? SessionDepositsDto.NONE : deposits.ofSession(session);
    }

    /** A setter so hand-built services keep compiling. */
    private RewardsStore rewards;

    @org.springframework.beans.factory.annotation.Autowired
    void setRewards(RewardsStore rewards) {
        this.rewards = rewards;
    }

    /** ADR-0086: voucher money, by how it was paid, less what was handed back. */
    private Map<TenderType, BigDecimal> voucherMoneyOf(PosSession session) {
        Map<TenderType, BigDecimal> money = new EnumMap<>(TenderType.class);
        if (rewards != null) {
            for (var m : rewards.voucherMoneyOfShift(session.getCompanyId(), session.getId())) {
                money.merge(TenderType.valueOf(m.tenderType()),
                        "SOLD".equals(m.type()) ? m.amount() : m.amount().negate(),
                        BigDecimal::add);
            }
        }
        return money;
    }

    private SessionVouchersDto vouchersOf(PosSession session, List<TenderSubtotalDto> tendered) {
        if (rewards == null) {
            return SessionVouchersDto.NONE;
        }
        List<TenderSubtotalDto> sold = new java.util.ArrayList<>();
        BigDecimal cancelledCash = BigDecimal.ZERO;
        for (var m : rewards.voucherMoneyOfShift(session.getCompanyId(), session.getId())) {
            if ("SOLD".equals(m.type())) {
                sold.add(new TenderSubtotalDto(TenderType.valueOf(m.tenderType()), m.amount()));
            } else if (TenderType.CASH.name().equals(m.tenderType())) {
                cancelledCash = cancelledCash.add(m.amount());
            }
        }
        return new SessionVouchersDto(sold, cancelledCash,
                subtotal(tendered, TenderType.VOUCHER), subtotal(tendered, TenderType.POINTS));
    }

    private static BigDecimal subtotal(List<TenderSubtotalDto> tendered, TenderType tender) {
        return tendered.stream().filter(t -> t.tenderType() == tender)
                .map(TenderSubtotalDto::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** What the shift took in tips, by payment type; none for a shift that took none. */
    private Map<TenderType, BigDecimal> tipsOf(PosSession session) {
        return tips == null ? Map.of() : tips.ofSession(session);
    }

    private List<TenderSubtotalDto> tipSubtotals(PosSession session) {
        return tipsOf(session).entrySet().stream()
                .map(t -> new TenderSubtotalDto(t.getKey(), t.getValue())).toList();
    }

    private PosTopUpDto topUp(PosSession session, String uid) {
        return tillCash.topUps(session).stream().filter(t -> t.uid().equals(uid)).findFirst()
                .orElseThrow(PosSessionServiceImpl::moveInFlight);
    }

    private TillCashStore.Safe requireSafe(PosSession session) {
        return tillCash.safeOf(session.getCompanyId(), session.getPosTillId())
                .orElseThrow(() -> new ConflictException("This till has no safe it can use. Ask a"
                        + " manager to choose one in the till's settings."));
    }

    private static String requireMoveKey(String raw, String prefix) {
        String key = raw == null ? "" : raw.trim();
        if (key.isEmpty() || prefix.length() + key.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new IllegalArgumentException("The till did not send a usable reference for this"
                    + " cash movement. Try again; if it keeps happening, report it to support.");
        }
        return key;
    }

    /**
     * Claims the key, or answers the uid of the movement already recorded under it. Called with the
     * shift locked, so a retry can only find a finished movement or none.
     */
    private String claimOrReplay(PosSession session, String key) {
        Long companyId = session.getCompanyId();
        if (expenseIdempotency.tryReserve(companyId, session.getId(), key) == 1) {
            return null;
        }
        PosExpenseIdempotency marker = expenseIdempotency.findByCompanyIdAndIdemKey(companyId, key)
                .orElseThrow(PosSessionServiceImpl::moveInFlight);
        if (!session.getId().equals(marker.getPosSessionId())) {
            throw new ConflictException("This cash movement was already recorded in another shift.");
        }
        if (marker.getPayoutUid() == null) {
            throw moveInFlight();
        }
        return marker.getPayoutUid();
    }

    private static ConflictException moveInFlight() {
        return PosSaleFlowException.inFlight("This cash movement is still being recorded. Wait a moment,"
                + " then check the till before entering it again.");
    }

    /**
     * Posts cash moving between the drawer and the safe, and tells the cash book. Dated today, like
     * a payout. The two sides are the company CASH account and the safe's own account.
     */
    private String postSafeMove(PosSession session, String moveUid, TillCashStore.Safe safe,
                                BigDecimal amount, boolean toSafe) {
        Long companyId = session.getCompanyId();
        String what = (toSafe ? "Safe drop " : "Float top-up ") + session.getSessionNumber();
        String journalUid;
        try {
            Long cash = glConfig.resolve(companyId, GlConfigKey.CASH).getId();
            String currency = companies.findScopedById(companyId)
                    .map(c -> c.getBaseCurrency()).orElse("TZS");
            journalUid = glPosting.post(new JournalEntryDraft(companyId, session.getBranchId(),
                    calendar.today(companyId), what, JournalSourceType.CASH_TRANSFER, moveUid, null,
                    actorId(), List.of(
                            new LineDraft(toSafe ? safe.glAccountId() : cash, amount,
                                    BigDecimal.ZERO, currency, what),
                            new LineDraft(toSafe ? cash : safe.glAccountId(), BigDecimal.ZERO,
                                    amount, currency, what)))).uid();
        } catch (RuntimeException ex) {
            log.warn("{} GL posting failed for company={}: {}", what, companyId, ex.toString());
            throw new ConflictException("This cash movement could not be recorded in the accounts,"
                    + " so nothing was saved. Ask your accountant to check the safe and cash account"
                    + " setup, then try again.");
        }
        publishCashMoved(session, session.getId(), moveUid,
                com.erp.modules.sales.domain.dto.PosCashMovedPayload.KIND_TRANSFER, journalUid, what);
        return journalUid;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /**
     * Normalises the client's {@code Idempotency-Key}: {@code null} means "no dedup requested".
     *
     * <p>Length is checked against the column (V98, {@code VARCHAR(80)}) rather than left to fail as
     * a database error, so an over-long key is a sentence the operator can act on instead of a 500.
     */
    private static String requireUsableKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim();
        if (key.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new ConflictException(
                    "The till sent an unusable reference for this expense. Record it again;"
                    + " if it keeps happening, report it to support.");
        }
        return key;
    }

    /**
     * Turns an existing marker into an answer.
     *
     * <p>Stamped marker → the ORIGINAL payout, whatever state the session is in now: that is the
     * whole point, and returning it costs nothing while re-posting would cost real money. Unstamped
     * → the winner is still inside its transaction, so this caller is told to wait rather than shown
     * a payout that may yet roll back.
     */
    private PosPayoutDto replayExpense(PosExpenseIdempotency marker) {
        if (marker.getPayoutUid() != null) {
            return payouts.findByUid(marker.getPayoutUid())
                    .map(PosSessionServiceImpl::toDto)
                    .orElseThrow(PosSessionServiceImpl::expenseInFlight);
        }
        throw expenseInFlight();
    }

    /** The one message for "an earlier attempt at this same expense has not finished yet". */
    private static ConflictException expenseInFlight() {
        return PosSaleFlowException.inFlight(
                "This expense is still being recorded. Wait a moment, then check the till's"
                + " payout list before entering it again — the cash has not been taken twice.");
    }

    @Override
    @Transactional(readOnly = true)
    public List<PosPayoutDto> listPayouts(String sessionUid) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        return payouts.findByPosSessionIdOrderByCreatedAtAscIdAsc(session.getId()).stream()
                .map(PosSessionServiceImpl::toDto)
                .toList();
    }

    /**
     * The cross-session till-expense report (K8) — what the shop's drawers actually paid out, by
     * category, over a date range.
     *
     * <p>Scoped to one company and asserted against the caller's active scope before a single row is
     * read, exactly as the session list is. Only EXPENSE rows are selected: folding refunds and
     * drawer drops into an "expense report" is the very confusion this feature removes.
     */
    @Override
    @Transactional(readOnly = true)
    public TillExpenseReportDto tillExpenseReport(Long companyId, LocalDate from, LocalDate to) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);

        LocalDate today    = calendar.today(companyId);
        LocalDate fromDate = (from != null) ? from : today.minusDays(DEFAULT_EXPENSE_REPORT_DAYS);
        LocalDate toDate   = (to != null) ? to : today;
        if (toDate.isBefore(fromDate)) {
            throw new ConflictException("The end date cannot be before the start date.");
        }

        // Half-open instant range: [fromDate 00:00, toDate+1 00:00) — an expense recorded at 23:59
        // on the closing day is inside the report, which a `<= toDate 00:00` bound would drop.
        List<PosPayoutDto> rows = payouts.findExpensesForCompanyBetween(
                        companyId, PosPayoutType.EXPENSE,
                        calendar.startOfDay(companyId, fromDate),
                        calendar.endOfDayExclusive(companyId, toDate))
                .stream()
                .map(PosSessionServiceImpl::toDto)
                .toList();

        BigDecimal total = rows.stream()
                .map(PosPayoutDto::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new TillExpenseReportDto(companyId, fromDate.toString(), toDate.toString(),
                total, rows.size(), rollUpByCategory(rows), rows);
    }

    @Override
    public PosSessionDto closeSession(String sessionUid, CloseSessionRequest req) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        requireOpenLocked(session);

        // Compute expected cash: opening + top-ups + cash-TENDER total − cash payouts (ADR-0029 D-3).
        // Only CASH tenders enter the physical drawer — card/mobile-money/cheque never do — so
        // the expected-cash formula must use the net CASH tender total, not invoice gross (busy-day
        // simulation bugfix: previously all tenders inflated "expected cash").
        // Cash tips are in the drawer until they are paid out (ADR-0085 A-5); so are cash deposits
        // taken for bookings, until they are given back (C-2).
        // All payouts (safe drops included) are outflows — subtract the total from expected.
        BigDecimal expected = expectedCash(session, computeCashTenderTotal(session),
                payouts.totalPayoutsForSession(session.getId()));

        session.setCountedCashAmount(req.countedCashAmount());
        session.setExpectedCashAmount(expected);
        session.setVarianceAmount(req.countedCashAmount().subtract(expected));
        session.setStatus(PosSessionStatus.CLOSED);
        session.setClosedAt(Instant.now());
        session.setNotes(req.notes());
        session.setUpdatedAt(Instant.now());
        session.setUpdatedBy(actorId());
        if (tillCash != null && req.counts() != null && !req.counts().isEmpty()) {
            Map<TenderType, BigDecimal> system = takings(session);
            system.put(TenderType.CASH, expected);
            tillCash.saveCounts(session, req.counts(), system, actorId());
        }

        audit.record(AuditEvent.of(AuditActions.POS_SESSION_CLOSE, "pos_sessions",
                session.getId(), session.getUid())
                .detail(Map.of("variance", session.getVarianceAmount().toPlainString())));
        return toDto(session);
    }

    /** What the shift took per payment type, tips, deposits and vouchers sold included. */
    private Map<TenderType, BigDecimal> takings(PosSession session) {
        Map<TenderType, BigDecimal> system = new EnumMap<>(TenderType.class);
        computeTenderSubtotals(session).forEach(t -> system.put(t.tenderType(), t.amount()));
        // Money received besides the sales: a tip by card is on the card machine's total too.
        tipsOf(session).forEach((tender, amount) -> system.merge(tender, amount, BigDecimal::add));
        depositsOf(session).taken()
                .forEach(t -> system.merge(t.tenderType(), t.amount(), BigDecimal::add));
        voucherMoneyOf(session).forEach(
                (tender, amount) -> system.merge(tender, amount, BigDecimal::add));
        return system;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionCountWarningDto> checkCount(String sessionUid, CloseSessionRequest req) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        requireOpen(session, session.getStatus());

        // POS-04: a blind cashier gets only the rules that say nothing about the expected cash.
        BigDecimal variance = maySettle()
                ? req.countedCashAmount().subtract(expectedCash(session,
                        computeCashTenderTotal(session), payouts.totalPayoutsForSession(session.getId())))
                : null;
        Map<TenderType, BigDecimal> counted = null;
        if (req.counts() != null) {
            counted = new EnumMap<>(TenderType.class);
            for (CloseSessionRequest.Count c : req.counts()) {
                counted.put(c.tenderType(), c.amount());
            }
        }
        return SessionCountCheck.check(req.countedCashAmount(), variance,
                session.getOpeningFloatAmount(), takings(session), counted, lastCount(session));
    }

    /** What the shift before this one counted on the same till; null when there was none. */
    private BigDecimal lastCount(PosSession session) {
        return sessions.findFirstByCompanyIdAndPosTillIdAndStatusNotAndOpenedAtLessThanOrderByOpenedAtDescIdDesc(
                        session.getCompanyId(), session.getPosTillId(), PosSessionStatus.OPEN,
                        session.getOpenedAt())
                .map(PosSession::getCountedCashAmount).orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public LastTillCountDto lastTillCount(String tillUid) {
        var till = tills.findByUid(tillUid)
                .orElseThrow(() -> NotFoundException.of("PosTill", tillUid));
        scopeGuard.assertCanActIn(RequestContext.get(), till.getCompanyId());
        if (mobileTillGuard.refusal(till, RequestContext.get()) != null) {
            return null; // this caller cannot open it anyway
        }
        return sessions.findFirstByCompanyIdAndPosTillIdAndStatusNotAndOpenedAtLessThanOrderByOpenedAtDescIdDesc(
                        till.getCompanyId(), till.getId(), PosSessionStatus.OPEN, Instant.now())
                .filter(s -> s.getCountedCashAmount() != null && s.getCountedCashAmount().signum() > 0)
                .filter(s -> tillCash == null || !tillCash.banked(s))
                .map(s -> new LastTillCountDto(s.getSessionNumber(),
                        s.getClosedAt() == null ? null : s.getClosedAt().toString(),
                        s.getCountedCashAmount()))
                .orElse(null);
    }

    /** The same check for the person about to reconcile, before the difference is posted. */
    private List<SessionCountWarningDto> countWarnings(PosSession s, List<PosSessionCountDto> counts,
            com.erp.modules.sales.domain.dto.LateSyncedSalesDto late) {
        if (s.getStatus() != PosSessionStatus.CLOSED || s.getCountedCashAmount() == null
                || s.getVarianceAmount() == null || !maySettle()) {
            return null;
        }
        // Late offline cash was in the drawer, so what it explains is not a difference any more.
        BigDecimal variance = late != null && late.adjustedVarianceAmount() != null
                ? late.adjustedVarianceAmount() : s.getVarianceAmount();
        Map<TenderType, BigDecimal> counted = new EnumMap<>(TenderType.class);
        counts.forEach(c -> counted.put(c.tenderType(), c.amount()));
        return SessionCountCheck.check(s.getCountedCashAmount(), variance, s.getOpeningFloatAmount(),
                        takings(s), counted, lastCount(s)).stream()
                .filter(w -> w.code() != SessionCountWarningDto.Code.OTHER_MONEY_NOT_COUNTED).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public XReadDto xRead(String sessionUid) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());

        XReadDto report = blindUnlessReconciler(buildXRead(session), false);
        auditReadPrint(session, AuditActions.POS_SESSION_XREAD, null, null);
        return report;
    }

    /**
     * Deliberately NOT {@code readOnly}. The report itself writes nothing, but the step-up
     * re-verification records its own MANDATORY audit row on success, and a MANDATORY insert inside a
     * read-only transaction is flushed nowhere — the record of who approved a manager override would
     * vanish silently, which is the one row this feature exists to leave behind.
     */
    @Override
    @Transactional
    public XReadDto xReadAuthorised(String sessionUid, AuthorisedReadRequest request) {
        // Load FIRST: every later decision — tenant scope, whose company the approval must hold in,
        // what the audit row points at — is resolved from the loaded row, never from a caller
        // parameter. That ordering is the standing tenant-isolation rule, not a stylistic choice.
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());

        String approver = requireReadAuthority(session, request, AuditActions.POS_SESSION_XREAD);
        XReadDto report = blindUnlessReconciler(buildXRead(session), approver != null);
        auditReadPrint(session, AuditActions.POS_SESSION_XREAD, approver, uidOf(request));
        return report;
    }

    @Override
    public ZReadDto reconcileSession(String sessionUid, ReconcileSessionRequest req) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        if (session.getStatus() != PosSessionStatus.CLOSED) {
            throw new ConflictException("Session must be CLOSED before reconciliation.");
        }
        String varianceReason = checkReconcileRules(session, req);

        // Post variance GL entry if non-zero (ADR-0029 D-4).
        // postVarianceGl propagates on missing GL config — the operator's command fails fast
        // (BR-INV-12 precedent: a human act, not an async handler, so fail-fast is correct).
        BigDecimal variance = session.getVarianceAmount();
        Long journalId = null;
        if (variance != null && variance.compareTo(BigDecimal.ZERO) != 0) {
            var varianceJournal = postVarianceGlOrRefuse(session, variance);
            journalId = varianceJournal.id();
            publishCashMoved(session, session.getId(), session.getUid(),
                    com.erp.modules.sales.domain.dto.PosCashMovedPayload.KIND_VARIANCE,
                    varianceJournal.uid(),
                    (variance.signum() > 0 ? "Till over " : "Till short ")
                            + session.getSessionNumber());
        }

        session.setVarianceJournalId(journalId);
        if (req.notes() != null) {
            session.setNotes(req.notes());
        }
        session.setVarianceReason(varianceReason);
        session.setStatus(PosSessionStatus.RECONCILED);
        session.setReconciledAt(Instant.now());
        session.setReconciledBy(actorId());
        session.setUpdatedAt(Instant.now());
        session.setUpdatedBy(actorId());

        audit.record(AuditEvent.of(AuditActions.POS_SESSION_RECONCILE, "pos_sessions",
                session.getId(), session.getUid())
                .detail(Map.of("variance", variance == null ? "0" : variance.toPlainString(),
                        "reason", varianceReason == null ? "" : varianceReason)));

        // Built through the same helper the re-readable GET uses, so reprinting a Z-read can never
        // drift from the one the reconcile call returned.
        return buildZRead(session);
    }

    /**
     * ADR-0084 A-6: not by the cashier of the shift (unless the company allows it, root included),
     * and with a reason when the difference is above the tolerance. {@code notes} counts as the
     * reason, because older tills send only that.
     *
     * @return the reason to keep on the shift, or null
     */
    private String checkReconcileRules(PosSession session, ReconcileSessionRequest req) {
        String reason = blankToNull(req.varianceReason());
        if (tillCash == null) {
            return reason;
        }
        TillCashStore.Rules rules = tillCash.rules(session.getCompanyId());
        if (!rules.allowSelf() && Objects.equals(session.getCashierId(), actorId())) {
            throw new ConflictException("You cannot reconcile your own shift. Ask another person who"
                    + " may reconcile tills to do it.");
        }
        if (!aboveTolerance(session, rules)) {
            return reason;
        }
        if (reason == null) {
            reason = blankToNull(req.notes());
        }
        if (reason == null || reason.length() < MIN_PAYOUT_REASON_LENGTH) {
            throw new ConflictException("The counted cash does not match. Write the reason for the"
                    + " difference, then reconcile again.");
        }
        return reason.length() <= MAX_VARIANCE_REASON_LENGTH ? reason
                : reason.substring(0, MAX_VARIANCE_REASON_LENGTH);
    }

    private static boolean aboveTolerance(PosSession s, TillCashStore.Rules rules) {
        return s.getVarianceAmount() != null
                && s.getVarianceAmount().abs().compareTo(rules.tolerance()) > 0;
    }

    @Override
    @Transactional(readOnly = true)
    public ZReadDto zRead(String sessionUid) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());

        requireReconciled(session);
        ZReadDto report = buildZRead(session);
        auditReadPrint(session, AuditActions.POS_SESSION_ZREAD, null, null);
        return report;
    }

    @Override
    @Transactional(readOnly = true)
    public SessionReportDto sessionReport(String sessionUid) {
        var session = requireSession(sessionUid);
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, session.getCompanyId());
        // The reports' branch rule: a branch-limited reader may not open another branch's session
        // (refused exactly as filtering a report to that branch is).
        if (branchReadGuard != null) {
            branchReadGuard.readScope(principal, session.getCompanyId(), session.getBranchId());
        }
        if (zReadBreakdown == null || sessionReportQuery == null) {
            throw new IllegalStateException("Session reports are not available on this server.");
        }

        ZReadDto z = buildZRead(session);
        var lateSales = lateSyncedSales(session);
        // Before the shift is settled this report must not tell a cashier what they were short,
        // nor the takings (items and waiters add up to them) it can be worked out from.
        boolean blind = session.getStatus() != PosSessionStatus.RECONCILED && !maySettle();
        if (blind) {
            z = z.withoutExpectedCash();
            lateSales = blind(lateSales);
        }
        Instant asAt = session.getClosedAt() != null ? session.getClosedAt() : Instant.now();
        return new SessionReportDto(session.getUid(), session.getSessionNumber(),
                session.getStatus(), z.branchName(), z.tillName(), z.cashierName(),
                z.openedAt(), z.closedAt(), z.reconciledAt(),
                session.getStatus() != PosSessionStatus.RECONCILED,
                z,
                blind ? List.of() : zReadBreakdown.items(session.getCompanyId(), session.getId()),
                blind ? List.of() : zReadBreakdown.waiters(session.getCompanyId(), session.getId()),
                sessionReportQuery.openBills(session.getCompanyId(), session.getBranchId(), asAt),
                lateSales);
    }

    /** Read-write for the same reason as {@link #xReadAuthorised} — see the note there. */
    @Override
    @Transactional
    public ZReadDto zReadAuthorised(String sessionUid, AuthorisedReadRequest request) {
        var session = requireSession(sessionUid);
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());

        String approver = requireReadAuthority(session, request, AuditActions.POS_SESSION_ZREAD);
        requireReconciled(session);
        ZReadDto report = buildZRead(session);
        auditReadPrint(session, AuditActions.POS_SESSION_ZREAD, approver, uidOf(request));
        return report;
    }

    // ---- X/Z-read authorisation (owner decision, 2026-08-12) -------------------

    /**
     * Decides whether this caller may open this session's X/Z-read, and on whose authority.
     *
     * <p><b>The problem.</b> A shop owner took the X/Z reads off the cashier role. Because
     * permission-denied actions are hidden at the till, the rows disappeared and the cashier could no
     * longer even ask — so the manager was called over to log in as themselves, which is worse than
     * the control it replaced. The shop-floor answer is the one every till already knows: leave the
     * button visible, and ask a manager to approve this one press.
     *
     * <p><b>Two ways past, and nothing else.</b>
     * <ol>
     *   <li>The caller holds {@value #READ_VIEW_PERMISSION} — unchanged behaviour, approval field
     *       ignored, nothing to escalate to.</li>
     *   <li>A named manager approved it. The client obtained that name by sending the manager's
     *       username and password to the step-up endpoint; what came back was a uid, never a token.
     *       This method re-resolves that uid from scratch: the person must be real, active, unlocked,
     *       somebody OTHER than the caller, and must genuinely hold
     *       {@value #READ_APPROVAL_PERMISSION} in {@code session.getCompanyId()} — the company of the
     *       LOADED session, never one the caller supplied.</li>
     * </ol>
     *
     * <p><b>Why a uid on a request is not a client asserting its own authorisation.</b> The caller
     * never states what it may do; it names a person, and a name grants nothing. The server does the
     * deciding, against data the caller cannot influence. A forged or guessed uid resolves to nobody
     * and is refused; a real user without the authority is refused; the caller's own uid is refused
     * (self-approval); every refusal is audited with the uid that was tried. The honest limit — the
     * same one the shipped sale-reversal path carries — is that a uid is not proof the password was
     * typed seconds ago; what it does guarantee is that the approval names a real, second, genuinely
     * authorised human, and that the name is on the record.
     *
     * <p><b>Nothing is issued, so nothing has to be revoked.</b> The elevation exists only for the
     * duration of this call: no token is minted, no state is stored, and the next report needs a
     * fresh approval. "Clears once viewed" is structural here, not a timer someone has to trust.
     *
     * @return the approving manager's username, or {@code null} when the caller was served on their
     *         own authority
     */
    private String requireReadAuthority(PosSession session, AuthorisedReadRequest request,
                                        String auditAction) {
        RequestContext.Principal caller = RequestContext.get();
        if (permissionResolver.hasPermission(caller, READ_VIEW_PERMISSION,
                System.currentTimeMillis())) {
            return null;
        }

        String authoriserUid = uidOf(request);
        if (authoriserUid == null || authoriserUid.isBlank()) {
            auditReadRefusal(session, auditAction, OUTCOME_NO_APPROVAL, authoriserUid);
            throw new ForbiddenException(
                    "This report needs a manager's approval. "
                    + "Ask a manager to approve it at the till, then try again.");
        }

        var verdict = stepUpAuth.verifyAuthoriserUid(
                authoriserUid, READ_APPROVAL_PERMISSION, session.getCompanyId());
        if (!verdict.authorised()) {
            auditReadRefusal(session, auditAction, OUTCOME_NOT_AUTHORISED, authoriserUid);
            throw new ForbiddenException(
                    "That manager is not authorised to approve this report. "
                    + "Ask a manager who can settle the till to approve it, then try again.");
        }
        return verdict.authoriserUsername();
    }

    /**
     * Records a served X/Z-read — every print, self-authorised or manager-approved (owner decision,
     * 2026-08-12).
     *
     * <p>Auditing overrides alone would be the wrong control: an X-read shows a shift's takings and
     * the cash that should be in the drawer, so "who read the till figures, when, and on whose
     * authority" is the thing worth knowing — and a trail that only fires on approvals cannot tell an
     * approved read from one nobody ever needed approval for.
     *
     * <p>{@code recordIndependent} because both read paths run under
     * {@code @Transactional(readOnly = true)}, where a MANDATORY insert would fail.
     */
    private void auditReadPrint(PosSession session, String auditAction, String approverUsername,
                                String approverUid) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("outcome", OUTCOME_SERVED);
        detail.put("sessionUid", session.getUid());
        detail.put("viewer", callerUsername());
        // "" means the viewer opened it on their own POS.SESSION.VIEW — no second person involved.
        detail.put("authorisedBy", approverUsername == null ? "" : approverUsername);
        detail.put("authorisedByUid", approverUid == null ? "" : approverUid);
        audit.recordIndependent(AuditEvent.of(auditAction, "pos_sessions",
                session.getId(), session.getUid()).detail(detail));
    }

    /**
     * Records a refused X/Z-read.
     *
     * <p>{@code recordIndependent} for the same reason {@code auditReversalRefusal} uses it: the
     * {@link ForbiddenException} that follows rolls this transaction back, so a row written inside it
     * would vanish along with the refusal — and "somebody tried to open the till figures with an
     * approval that did not check out" is exactly what an investigation is looking for.
     */
    private void auditReadRefusal(PosSession session, String auditAction, String outcome,
                                  String attemptedApproverUid) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("outcome", outcome);
        detail.put("sessionUid", session.getUid());
        detail.put("viewer", callerUsername());
        detail.put("authorisedByUid",
                attemptedApproverUid == null ? "" : attemptedApproverUid);
        audit.recordIndependent(AuditEvent.of(auditAction, "pos_sessions",
                session.getId(), session.getUid()).detail(detail));
    }

    private static String uidOf(AuthorisedReadRequest request) {
        return request == null ? null : request.authorisedByUid();
    }

    private static String callerUsername() {
        var p = RequestContext.get();
        return p == null || p.username() == null ? "" : p.username();
    }

    // ---- helpers ---------------------------------------------------------------

    /**
     * The X-read record, state rule included — the single body behind both the plain GET and the
     * manager-authorised POST, so the two can never print different figures or disagree about which
     * session states are readable.
     */
    private XReadDto buildXRead(PosSession session) {
        requireOpenOrClosed(session);

        BigDecimal cashTenderTotal  = computeCashTenderTotal(session);
        BigDecimal grossTurnover    = computeGrossTurnoverTotal(session);
        BigDecimal totalPayouts     = payouts.totalPayoutsForSession(session.getId());
        BigDecimal expected         = expectedCash(session, cashTenderTotal, totalPayouts);
        long invoiceCount           = countPosInvoices(session);
        SessionLabels labels        = labelsFor(List.of(session));

        return new XReadDto(session.getUid(),
                session.getPosTillId(), labels.tillName(session.getPosTillId()),
                session.getCashierId(), labels.cashierName(session.getCashierId()),
                session.getBranchId(), labels.branchName(session.getBranchId()),
                session.getOpenedAt().toString(), session.getOpeningFloatAmount(),
                grossTurnover, cashTenderTotal, totalPayouts, expected, invoiceCount,
                computeTenderSubtotals(session), computePayoutSubtotals(session),
                safeDropTotal(session), topUpTotal(session), countsOf(session),
                tipSubtotals(session), depositsOf(session),
                vouchersOf(session, computeTenderSubtotals(session)));
    }

    private BigDecimal expectedCash(PosSession session, BigDecimal cashTaken, BigDecimal paidOut) {
        return session.getOpeningFloatAmount().add(topUpTotal(session)).add(cashTaken)
                .add(tipsOf(session).getOrDefault(TenderType.CASH, BigDecimal.ZERO))
                .add(depositsOf(session).takenBy(TenderType.CASH))
                .add(voucherMoneyOf(session).getOrDefault(TenderType.CASH, BigDecimal.ZERO))
                .subtract(paidOut);
    }

    private BigDecimal topUpTotal(PosSession session) {
        return tillCash == null ? BigDecimal.ZERO : tillCash.topUpTotal(session);
    }

    private BigDecimal safeDropTotal(PosSession session) {
        return payouts.payoutBreakdownForSession(session.getId()).stream()
                .filter(p -> p.payoutType() == PosPayoutType.SAFE_DROP)
                .map(PayoutSubtotalDto::amount).findFirst().orElse(BigDecimal.ZERO);
    }

    private List<PosSessionCountDto> countsOf(PosSession session) {
        return tillCash == null ? List.of() : tillCash.counts(session);
    }

    /**
     * A Z-read is the FINAL end-of-shift report, so it exists only once the shift has been settled.
     * Unchanged by the authorised path: a manager's approval opens a report that exists, it does not
     * bring one into being early.
     */
    private void requireReconciled(PosSession session) {
        if (session.getStatus() != PosSessionStatus.RECONCILED) {
            throw new ConflictException(
                    "This session has not been reconciled yet, so there is no Z-read for it. "
                            + "Close and reconcile the session first; use the X-read until then.");
        }
    }

    /**
     * Single source of the Z-read record — used both by {@link #reconcileSession} (which returns it
     * once, from the mutated-and-about-to-flush session) and by {@link #zRead} (which recomputes it
     * from persisted data on demand). Every figure is either a persisted session column or an
     * aggregate over persisted rows, so the report is reproducible for the life of the session.
     */
    private ZReadDto buildZRead(PosSession session) {
        SessionLabels labels = labelsFor(List.of(session));
        return new ZReadDto(session.getUid(),
                session.getPosTillId(), labels.tillName(session.getPosTillId()),
                session.getCashierId(), labels.cashierName(session.getCashierId()),
                session.getBranchId(), labels.branchName(session.getBranchId()),
                session.getOpenedAt() == null ? null : session.getOpenedAt().toString(),
                session.getClosedAt() == null ? null : session.getClosedAt().toString(),
                session.getReconciledAt() == null ? null : session.getReconciledAt().toString(),
                session.getOpeningFloatAmount(),
                computeGrossTurnoverTotal(session),
                computeCashTenderTotal(session),
                payouts.totalPayoutsForSession(session.getId()),
                session.getExpectedCashAmount(),
                session.getCountedCashAmount(),
                session.getVarianceAmount(),
                session.getVarianceJournalId(),
                countPosInvoices(session),
                computeTenderSubtotals(session),
                computePayoutSubtotals(session),
                zReadBreakdown == null ? null
                        : zReadBreakdown.forSession(session.getCompanyId(), session.getId()),
                safeDropTotal(session), topUpTotal(session), countsOf(session),
                tipSubtotals(session), depositsOf(session),
                vouchersOf(session, computeTenderSubtotals(session)));
    }

    /**
     * The one path that persists a payout: save the row, account for it, audit it. Both
     * {@link #recordPayout} and {@link #recordExpense} go through here so a PAID_OUT and an EXPENSE
     * cannot drift apart in how they are stored, posted or logged.
     */
    private PosPayoutDto savePostAndAudit(PosSession session, PosSessionPayout payout,
                                          PayoutApproval approval) {
        PosSessionPayout saved = payouts.save(payout);
        postPayoutGl(session, saved);
        auditPayout(saved, approval);
        return toDto(saved);
    }

    private void auditPayout(PosSessionPayout saved, PayoutApproval approval) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("type", saved.getPayoutType().name());
        detail.put("amount", saved.getAmount().toPlainString());
        detail.put("category", saved.getCategory() == null ? "" : saved.getCategory());
        detail.put("glEntryUid", saved.getJournalEntryUid() == null ? "" : saved.getJournalEntryUid());
        // POS-05: how this cash left the drawer - on the operator's own authority, approved by a
        // named manager, or (an older till sending no approval) with nobody's approval at all.
        detail.put("authorisation", approval.mode());
        detail.put("authorisedBy", approval.username() == null ? "" : approval.username());
        detail.put("authorisedByUid", approval.uid() == null ? "" : approval.uid());
        audit.record(AuditEvent.of(AuditActions.POS_SESSION_PAYOUT, "pos_session_payouts",
                saved.getId(), saved.getUid()).detail(detail));
    }

    /**
     * Decides on whose authority cash may leave the drawer (POS-02, POS-05).
     *
     * <ul>
     *   <li>A caller who holds the authority themselves needs nobody - they are the person a cashier
     *       would have called over.</li>
     *   <li>Otherwise a manager's step-up uid is re-resolved here, exactly as a sale reversal's is:
     *       a real, active, different user who holds the authority in THIS session's company. A uid
     *       that does not check out is refused and the attempt audited.</li>
     *   <li>No uid at all: a float top-up is refused ({@code required}). A PAID_OUT, EXPENSE or safe
     *       drop is still accepted so OrbixPOS 1.5.x tills keep working, and is audited {@code NONE}
     *       (unapproved) so the owner can see every one.</li>
     * </ul>
     *
     * <p>The refusal without approval is a 409 with a plain sentence rather than a 403, because a
     * 1.5.x till shows the server's text only for non-403 errors - a 403 would read as a bare "You do
     * not have permission".
     */
    private PayoutApproval requirePayoutAuthority(PosSession session, String type, boolean required,
                                                  String authorisedByUid) {
        if (maySettle()) {
            return new PayoutApproval(PAYOUT_AUTH_SELF, null, null);
        }

        String uid = authorisedByUid == null || authorisedByUid.isBlank()
                ? null : authorisedByUid.strip();
        if (uid == null) {
            if (required) {
                auditPayoutRefusal(session, type, OUTCOME_NO_APPROVAL, null);
                throw new ConflictException("Adding cash to the till needs a manager. "
                        + "Ask a manager who can settle the till to approve it, then try again.");
            }
            return new PayoutApproval(PAYOUT_AUTH_NONE, null, null);
        }

        var verdict = stepUpAuth.verifyAuthoriserUid(
                uid, PAYOUT_APPROVAL_PERMISSION, session.getCompanyId());
        if (!verdict.authorised()) {
            auditPayoutRefusal(session, type, OUTCOME_NOT_AUTHORISED, uid);
            throw new ForbiddenException(
                    "That manager is not authorised to approve cash in or out of the till. "
                    + "Ask a manager who can settle the till to approve it, then try again.");
        }
        return new PayoutApproval(PAYOUT_AUTH_APPROVED, verdict.authoriserUsername(), uid);
    }

    /** A refused payout, recorded outside the transaction the refusal rolls back. */
    private void auditPayoutRefusal(PosSession session, String type, String outcome,
                                    String attemptedApproverUid) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("outcome", outcome);
        detail.put("type", type);
        detail.put("sessionUid", session.getUid());
        detail.put("authorisedByUid", attemptedApproverUid == null ? "" : attemptedApproverUid);
        audit.recordIndependent(AuditEvent.of(AuditActions.POS_SESSION_PAYOUT, "pos_sessions",
                session.getId(), session.getUid()).detail(detail));
    }

    /**
     * POS-04 blind cash-up: only someone who may settle the till sees what the drawer should hold.
     * A manager-approved read was approved by exactly such a person, so it is served whole.
     */
    private XReadDto blindUnlessReconciler(XReadDto report, boolean managerApproved) {
        return managerApproved || maySettle() ? report : report.withoutExpectedCash();
    }

    /** May the caller settle tills — and so see what a drawer should hold? */
    private boolean maySettle() {
        return permissionResolver.hasPermission(RequestContext.get(), PAYOUT_APPROVAL_PERMISSION,
                System.currentTimeMillis());
    }

    /** What a list or a session shows this caller about reconciling: whether, and by what rules. */
    private record SettleView(boolean maySettle, TillCashStore.Rules rules) {}

    private SettleView settleView(Long companyId) {
        return new SettleView(maySettle(), tillCash == null ? null : tillCash.rules(companyId));
    }

    private static com.erp.modules.sales.domain.dto.LateSyncedSalesDto blind(
            com.erp.modules.sales.domain.dto.LateSyncedSalesDto late) {
        return late == null ? null : new com.erp.modules.sales.domain.dto.LateSyncedSalesDto(
                late.count(), late.grossTotalAmount(), late.cashAmount(), null);
    }

    /**
     * The reason is mandatory and trimmed here as well as bean-validated (K8), so a payload of
     * spaces cannot become an expense record nobody can explain later.
     */
    private static String requireReason(String raw) {
        String reason = raw == null ? "" : raw.trim();
        if (reason.length() < MIN_PAYOUT_REASON_LENGTH) {
            throw new ConflictException(
                    "Say what this cash is for before taking it out of the till"
                    + " (a few words is enough).");
        }
        return reason;
    }

    /**
     * Refuses an expense that repeats one already recorded on this session within
     * {@link #EXPENSE_DUPLICATE_WINDOW} (UAT finding C4).
     *
     * <p><b>The comparison, exactly.</b> Two expenses are "the same payment" when ALL of these hold:
     * <ul>
     *   <li>same POS session — a different till or a different shift is a different payment;</li>
     *   <li>payout type EXPENSE — a refund or a drawer drop is never merged with an expense;</li>
     *   <li>same amount, compared by numeric value ({@code compareTo}), so {@code 1234} and
     *       {@code 1234.00} are the same money;</li>
     *   <li>same category, trimmed and case-insensitive;</li>
     *   <li>same reason, trimmed and case-insensitive;</li>
     *   <li>recorded no earlier than {@code now − EXPENSE_DUPLICATE_WINDOW}.</li>
     * </ul>
     * Anything else — a different amount, bucket, note, session, or the same expense after the
     * window — is a distinct payment and is recorded normally. Wording the note differently is
     * therefore also the escape hatch for a real second payment inside the window, and it leaves the
     * expense report able to tell the two apart, which an identical pair never could.
     *
     * <p>Reads the session's own payouts (a shift's worth of rows, already loaded by the same query
     * the payout list uses) and filters here rather than adding a repository query: the set is small
     * and bounded by one session, and the comparison is a business rule, not a database predicate.
     */
    private void rejectRepeatedExpense(PosSession session, BigDecimal amount,
                                        String category, String reason) {
        Instant cutoff = Instant.now().minus(EXPENSE_DUPLICATE_WINDOW);
        boolean repeated = payouts.findByPosSessionIdOrderByCreatedAtAscIdAsc(session.getId())
                .stream()
                .anyMatch(p -> p.getPayoutType() == PosPayoutType.EXPENSE
                        && p.getCreatedAt() != null
                        && !p.getCreatedAt().isBefore(cutoff)
                        && p.getAmount() != null && p.getAmount().compareTo(amount) == 0
                        && sameText(p.getCategory(), category)
                        && sameText(p.getReason(), reason));
        if (repeated) {
            throw new ConflictException(
                    "That expense was already recorded a moment ago, so no extra cash was taken"
                    + " out of the till. If this is a second, separate payment, record it again in"
                    + " a couple of minutes or note what makes it different.");
        }
    }

    /** Trimmed, case-insensitive text match used by the repeated-expense comparison. */
    private static boolean sameText(String recorded, String candidate) {
        return recorded != null && recorded.trim().equalsIgnoreCase(candidate.trim());
    }

    /**
     * The category is what the expense report groups by, so a blank one would produce a bucket
     * nobody can act on. Trimmed and length-checked against the column (V94) rather than truncated —
     * silently cutting an operator's words is how a report stops meaning what it says.
     */
    private static String requireCategory(String raw) {
        String category = raw == null ? "" : raw.trim();
        if (category.length() < MIN_EXPENSE_CATEGORY_LENGTH
                || category.length() > MAX_EXPENSE_CATEGORY_LENGTH) {
            throw new ConflictException(
                    "Choose a short expense category (up to " + MAX_EXPENSE_CATEGORY_LENGTH
                    + " characters) — for example transport, water or casual labour.");
        }
        return category;
    }

    /**
     * Posts the GL entry for cash leaving the drawer — DR expense / CR cash (K8), and records the
     * account and journal on the payout row (V94).
     *
     * <p><b>The defect this closes.</b> A payout wrote a row and an audit event and nothing else.
     * Expected cash already nets payouts, so a correctly-recorded payout produces a ZERO variance and
     * the reconcile posting never sees it either. The result was that GL cash was overstated and the
     * P&amp;L understated by the value of every till payout ever taken.
     *
     * <p><b>Why it cannot double-count.</b> Against the reconcile posting: that entry books only the
     * variance (counted − expected), and expected already nets this payout, so the two are
     * orthogonal — a payout changes cash here and leaves the variance untouched. Against the sale
     * void: a {@code REFUND} payout is deliberately NOT posted. A POS refund is normally taken
     * through {@code reverseSale}, whose invoice void already reverses the cash leg; posting here as
     * well would credit cash twice for the same refund. Refund accounting belongs to the sale-void /
     * credit-note path and stays there.
     *
     * <p><b>Idempotency is now a persisted fact, not just atomicity.</b> The journal is still posted
     * in the same transaction that inserts the payout row (through {@link GLPostingService}, not the
     * REQUIRES_NEW invoker), so a failure takes the row down with it. On top of that, V94's
     * {@code journal_entry_uid} records the journal ON the row: a non-null value means "already
     * posted", and this method returns it untouched instead of raising a second entry. That is what
     * makes a replay — a retried command, a re-post sweep over existing rows — safe by construction
     * rather than by there happening to be only one caller.
     *
     * <p><b>The expense account (V97).</b> The debit goes to the account mapped to
     * {@link GlConfigKey#POS_TILL_EXPENSE}, and that account id is written to {@code gl_account_id}
     * so an accountant can see what a till payout actually hit and reclassify from the expense report
     * rather than reverse-engineer it from the journal. It used to go to
     * {@link GlConfigKey#POS_CASH_SHORT} — "Cash Short / Till Shortage" — which is a VARIANCE account
     * whose entire purpose is detecting drawer discrepancies: filling it with bus fares destroyed
     * that control signal AND misclassified operating expense by nature on the P&amp;L. There is
     * deliberately NO fallback to the shortage account; see
     * {@link #resolveTillExpenseAccount(Long)}. Per-category account mapping would need its own
     * configuration table and is deliberately not invented here.
     *
     * @return the journal's uid, or {@code null} when this payout type raises no entry
     */
    private String postPayoutGl(PosSession session, PosSessionPayout payout) {
        // The idempotency guard: a payout that already carries a journal is never posted again.
        if (payout.isPostedToGl()) {
            return payout.getJournalEntryUid();
        }
        if (!raisesGlEntry(payout.getPayoutType())) {
            return null;
        }
        Long companyId = session.getCompanyId();
        // Resolved OUTSIDE the try: its refusal is a specific, actionable sentence about the expense
        // account, and the catch below would flatten it into the generic one.
        ChartOfAccount expenseAcct = resolveTillExpenseAccount(companyId);
        try {
            ChartOfAccount cashAcct    = glConfig.resolve(companyId, GlConfigKey.CASH);
            // findScopedById, not findById: the id is the session's own company, never caller input,
            // and the named finder keeps this out of the confused-deputy guard's way.
            // Lambda, not a method reference: a method reference would need the iam Company ENTITY
            // imported into the sales module, which the module-boundary rule forbids.
            String currency = companies.findScopedById(companyId)
                    .map(c -> c.getBaseCurrency())
                    .orElse("TZS");
            BigDecimal amount = payout.getAmount();
            boolean isExpense = payout.getPayoutType() == PosPayoutType.EXPENSE;
            String  memo      = isExpense ? "Till expense: " + payout.getCategory() : "Till payout";
            var draft = new JournalEntryDraft(
                    companyId, session.getBranchId(),
                    calendar.today(companyId),
                    (isExpense ? "POS till expense " : "POS till payout ")
                            + session.getSessionNumber(),
                    JournalSourceType.CASH_DIRECT, payout.getUid(),
                    null, actorId(),
                    List.of(new LineDraft(expenseAcct.getId(), amount, BigDecimal.ZERO, currency,
                                    memo),
                            new LineDraft(cashAcct.getId(), BigDecimal.ZERO, amount, currency,
                                    "Cash out of till")));
            String journalUid = glPosting.post(draft).uid();
            // Persist the account and the journal on the row itself — this is what makes the next
            // attempt a no-op and what the expense report reads back.
            payout.markPostedToGl(expenseAcct.getId(), journalUid);
            // ARC-08: the cash book mirrors the cash leg (POS-03 semantics unchanged: same entry).
            publishCashMoved(session, payout.getId(), payout.getUid(),
                    com.erp.modules.sales.domain.dto.PosCashMovedPayload.KIND_PAYOUT, journalUid,
                    (isExpense ? "Till expense " : "Till payout ") + session.getSessionNumber()
                            + (isExpense ? " - " + payout.getCategory() : ""));
            return journalUid;
        } catch (RuntimeException ex) {
            // Fail-fast, and take the payout row down with it: cash that cannot be accounted for
            // must not be recorded as if it had been. Technical detail goes to the log only.
            log.warn("POS payout GL posting failed for company={} session={} — payout refused: {}",
                    companyId, session.getSessionNumber(), ex.toString());
            throw new ConflictException(
                    "This payout could not be recorded in the accounts, so no cash was taken out."
                    + " Ask your accountant to check the till expense and cash account setup,"
                    + " then try again.");
        }
    }

    /**
     * ARC-08: one {@code POS.CASH.MOVED} outbox row, in the caller's transaction, so the cash book
     * writes the cash leg of the journal just posted. Carries no amounts — the consumer reads the
     * posted journal back, so the cash row and the ledger cannot disagree.
     */
    private void publishCashMoved(PosSession session, Long aggregateId, String sourceUid,
                                  String kind, String journalUid, String memo) {
        if (outbox == null || journalUid == null) {
            return;
        }
        outbox.publish(com.erp.platform.events.DomainEventType.POS_CASH_MOVED,
                com.erp.platform.events.DomainEventType.AGG_POS_SESSION,
                aggregateId, sourceUid, session.getCompanyId(), session.getBranchId(),
                new com.erp.modules.sales.domain.dto.PosCashMovedPayload(
                        kind, sourceUid, journalUid, memo));
    }

    /**
     * The account a till payout is debited to — the {@link GlConfigKey#POS_TILL_EXPENSE} mapping,
     * provisioned on demand (V97).
     *
     * <p><b>Self-healing.</b> {@link TillExpenseGlSeeder#ensureMapping(Long)} runs first and is a
     * single indexed read once the mapping exists. An upgraded tenant is normally already healed by
     * the seeder's start-up pass; this call is the backstop for a company created between two boots,
     * and it commits the mapping in a transaction of its own — so the mapping survives even if this
     * expense is refused a moment later, instead of rolling back with it and leaving the next
     * attempt in the same state. It never throws: when it cannot provision, the resolve below
     * produces the actionable refusal.
     *
     * <p><b>No fallback, on purpose.</b> If the mapping still cannot be resolved — the chart is
     * missing, or someone mapped the key to an account and then archived it — this refuses the
     * payout with a sentence the finance team can act on. Falling back to
     * {@link GlConfigKey#POS_CASH_SHORT} is exactly the bug being fixed: a refusal somebody has to
     * deal with beats a silent misposting nobody will ever notice.
     */
    private ChartOfAccount resolveTillExpenseAccount(Long companyId) {
        try {
            tillExpenseGl.ensureMapping(companyId);
            return glConfig.resolve(companyId, GlConfigKey.POS_TILL_EXPENSE);
        } catch (RuntimeException ex) {
            // Technical detail (which key, which account, why) goes to the log ONLY.
            log.warn("Till expense account unresolved for company={} — payout refused: {}",
                    companyId, ex.toString());
            throw new ConflictException(
                    "No account has been set up for till expenses, so this cash cannot be recorded"
                    + " and none was taken out. Ask your accountant to set the till expense account"
                    + " in the General Ledger settings, then try again.");
        }
    }

    /**
     * Which payout types move money the ledger has to hear about. PAID_OUT and EXPENSE both take
     * cash out of the business; a REFUND's cash leg is already reversed by the invoice void, so
     * posting it here would credit cash twice for one refund.
     */
    private static boolean raisesGlEntry(PosPayoutType type) {
        return type == PosPayoutType.PAID_OUT || type == PosPayoutType.EXPENSE;
    }

    /**
     * Groups the reported expenses into their buckets, biggest spend first — the line an owner
     * should question is the one at the top. Ties break on category name so two reads of the same
     * period are byte-identical. Computed in Java over the rows the report already carries, so the
     * roll-up and the detail can never disagree about what was included.
     */
    private static List<TillExpenseCategoryTotalDto> rollUpByCategory(List<PosPayoutDto> rows) {
        Map<String, BigDecimal> amounts = new LinkedHashMap<>();
        Map<String, Long>       counts  = new LinkedHashMap<>();
        for (PosPayoutDto row : rows) {
            // Pre-V94 rows cannot be EXPENSE (the type did not exist), so a null category here would
            // mean a row written around the API — bucket it visibly rather than dropping it.
            String key = (row.category() == null || row.category().isBlank())
                    ? UNCATEGORISED_EXPENSE : row.category();
            amounts.merge(key, row.amount(), BigDecimal::add);
            counts.merge(key, 1L, Long::sum);
        }
        List<TillExpenseCategoryTotalDto> byCategory = new ArrayList<>(amounts.size());
        amounts.forEach((category, amount) ->
                byCategory.add(new TillExpenseCategoryTotalDto(category, amount, counts.get(category))));
        byCategory.sort((a, b) -> {
            int byAmountDescending = b.amount().compareTo(a.amount());
            return byAmountDescending != 0
                    ? byAmountDescending
                    : a.category().compareTo(b.category());
        });
        return List.copyOf(byCategory);
    }

    private static PosPayoutDto toDto(PosSessionPayout p) {
        return new PosPayoutDto(p.getId(), p.getUid(), p.getCompanyId(), p.getBranchId(),
                p.getPosSessionId(), p.getPayoutType(), p.getAmount(), p.getCategory(),
                p.getReason(),
                p.getCreatedAt() == null ? null : p.getCreatedAt().toString(),
                p.getCreatedBy(), p.getGlAccountId(), p.getJournalEntryUid());
    }

    /**
     * Posts the POS variance journal (ADR-0029 D-4).
     * <ul>
     *   <li>Over (variance > 0): DR CASH / CR POS_CASH_OVER 4900</li>
     *   <li>Short (variance &lt; 0): DR POS_CASH_SHORT 5170 / CR CASH</li>
     * </ul>
     * Currency comes from the company's base currency (ADR-0005; never hardcoded).
     * Posting date is the session's closed_at date so the entry falls in the correct GL period.
     * Exceptions propagate: a missing GL config must fail the operator's reconcile command
     * (ADR-0029 D-4 / BR-INV-12 precedent — not silently swallowed).
     */
    private com.erp.modules.gl.domain.dto.JournalEntryDto postVarianceGl(PosSession session,
                                                                           BigDecimal variance) {
        var cashAcct = glConfig.resolve(session.getCompanyId(), GlConfigKey.CASH);
        // Currency from company base currency (ADR-0005) — not hardcoded
        String currency = companies.findById(session.getCompanyId())
                .map(c -> c.getBaseCurrency())
                .orElse("TZS");
        // Posting date = session close date (not today) so GL period matches the session
        LocalDate postingDate = calendar.dateOf(session.getCompanyId(), session.getClosedAt());
        BigDecimal abs = variance.abs();
        LineDraft debitLine;
        LineDraft creditLine;
        if (variance.compareTo(BigDecimal.ZERO) > 0) {
            // over: DR Cash, CR POS_CASH_OVER
            var overAcct = glConfig.resolve(session.getCompanyId(), GlConfigKey.POS_CASH_OVER);
            debitLine  = new LineDraft(cashAcct.getId(), abs, BigDecimal.ZERO, currency, "POS cash over");
            creditLine = new LineDraft(overAcct.getId(), BigDecimal.ZERO, abs, currency, "POS cash over income");
        } else {
            // short: DR POS_CASH_SHORT, CR Cash
            var shortAcct = glConfig.resolve(session.getCompanyId(), GlConfigKey.POS_CASH_SHORT);
            debitLine  = new LineDraft(shortAcct.getId(), abs, BigDecimal.ZERO, currency, "POS cash short expense");
            creditLine = new LineDraft(cashAcct.getId(), BigDecimal.ZERO, abs, currency, "POS cash short");
        }
        var draft = new JournalEntryDraft(
                session.getCompanyId(), session.getBranchId(), postingDate,
                "POS session variance " + session.getSessionNumber(),
                JournalSourceType.POS_VARIANCE, session.getUid(),
                null, actorId(), List.of(debitLine, creditLine));
        // ACC-20: posted in the reconcile's OWN transaction so the journal and the RECONCILED status
        // commit together or not at all. The former glInvoker.postInNewTx swallowed every failure
        // and returned null, so the session read "reconciled" while the shortage never reached the
        // P&L.
        return glPosting.post(draft);
    }

    /**
     * Posts the variance journal or refuses the reconcile with a sentence a supervisor can act on
     * (ACC-20). The technical reason goes to the log only.
     */
    private com.erp.modules.gl.domain.dto.JournalEntryDto postVarianceGlOrRefuse(
            PosSession session, BigDecimal variance) {
        try {
            return postVarianceGl(session, variance);
        } catch (RuntimeException ex) {
            log.warn("POS variance GL posting failed for company={} session={} — reconcile refused: {}",
                    session.getCompanyId(), session.getSessionNumber(), ex.toString());
            throw new ConflictException(
                    "This till could not be reconciled because the cash difference could not be"
                    + " recorded in the accounts. Ask your accountant to check the accounts setup"
                    + " for this date, then try again.");
        }
    }

    /**
     * Net CASH tender retained in the till drawer — the ONLY figure that belongs in the
     * expected-cash arithmetic. See {@link SalesInvoicePaymentRepository#sumCashTenderByPosSession}.
     */
    private BigDecimal computeCashTenderTotal(PosSession session) {
        BigDecimal cashSales = tenderPayments.sumCashTenderByPosSession(session.getId());
        // G-44: plus customers' debts paid in cash at this till (receipts stamped with the
        // session's reference by PosDebtPaymentServiceImpl). Without this a debt payment would
        // read as a drawer overage and post a false cash gain at reconcile.
        if (tillDebtReceipts == null) {
            return cashSales;
        }
        BigDecimal debtCash = tillDebtReceipts.sumLiveCashByReference(session.getCompanyId(),
                TillDebtReference.of(session.getSessionNumber()));
        return debtCash == null || debtCash.signum() == 0 ? cashSales : cashSales.add(debtCash);
    }

    /** Gross turnover across every tender type — reporting/display figure only. */
    private BigDecimal computeGrossTurnoverTotal(PosSession session) {
        return invoices.sumGrossByPosSession(session.getId());
    }

    private List<TenderSubtotalDto> computeTenderSubtotals(PosSession session) {
        return tenderPayments.sumByPosSessionGroupedByTender(session.getId());
    }

    /**
     * Per-type breakdown of the merged "Payouts" figure — refunds, drawer drops and till expenses
     * printed as three separate lines (K1's printed Z-read, K8's expense reporting).
     *
     * <p>Zero-filled to one row per {@link PosPayoutType} in enum order: the query only returns
     * types the session actually recorded, but a report whose rows appear and disappear between
     * shifts is unreadable, and a stable list keeps two reads of the same session identical. The
     * amounts always sum back to {@code totalPayoutsForSession}, since both aggregate the same rows.
     *
     * <p>EXPENSE is a real payout type since V94, so an expense no longer hides inside PAID_OUT: a
     * printed Z that lumped a refund together with a paid-out expense is the defect this fixes.
     * Adding a value to {@link PosPayoutType} adds its line here automatically — except those in
     * {@link #LISTED_ONLY_WHEN_USED}, so a shop without a safe, tips or deposits sees no change.
     */
    private List<PayoutSubtotalDto> computePayoutSubtotals(PosSession session) {
        Map<PosPayoutType, PayoutSubtotalDto> recorded = payouts
                .payoutBreakdownForSession(session.getId()).stream()
                .collect(Collectors.toMap(PayoutSubtotalDto::payoutType, row -> row));
        return Arrays.stream(PosPayoutType.values())
                .filter(type -> !LISTED_ONLY_WHEN_USED.contains(type) || recorded.containsKey(type))
                .map(type -> recorded.getOrDefault(type,
                        new PayoutSubtotalDto(type, BigDecimal.ZERO, 0L)))
                .toList();
    }

    private long countPosInvoices(PosSession session) {
        return invoices.countByPosSession(session.getId());
    }

    /** {@link #requireOpen} on the status as it is once no other cash movement is running. */
    private void requireOpenLocked(PosSession session) {
        requireOpen(session, tillCash == null ? session.getStatus() : tillCash.lock(session));
    }

    private void requireOpen(PosSession session, PosSessionStatus status) {
        if (status != PosSessionStatus.OPEN) {
            throw new ConflictException("Session " + session.getSessionNumber() + " is not OPEN.");
        }
    }

    /**
     * An X-read is a read, not a state change, so it stays valid after the shift ends: a manager
     * must be able to re-examine a CLOSED session that has not been reconciled yet. Once the
     * session is RECONCILED the Z-read is the authoritative end-of-shift report, so callers are
     * sent there rather than shown a second, subtly different summary.
     */
    private void requireOpenOrClosed(PosSession session) {
        // OPEN → CLOSED → RECONCILED: everything except the terminal state is X-readable.
        if (session.getStatus() == PosSessionStatus.RECONCILED) {
            throw new ConflictException("Session " + session.getSessionNumber()
                    + " has been reconciled — open its Z-read for the final figures.");
        }
    }

    private PosSession requireSession(String uid) {
        return sessions.findByUid(uid).orElseThrow(() -> NotFoundException.of("PosSession", uid));
    }

    private Long actorId() {
        var p = RequestContext.get();
        return (p != null) ? p.userId() : null;
    }

    private PosSessionDto toDto(PosSession s) {
        var late = lateSyncedSales(s);
        var counts = countsOf(s);
        return toDto(s, labelsFor(List.of(s)), settleView(s.getCompanyId()), late, counts,
                countWarnings(s, counts, late));
    }

    /**
     * ADR-0076 D-6: late synced sales of a closed shift — offline sales linked to it that reached
     * the server after it closed — and the over/short once their cash is explained. Derived from
     * the invoices; null for an open shift and when there are none.
     */
    private com.erp.modules.sales.domain.dto.LateSyncedSalesDto lateSyncedSales(PosSession s) {
        if (s.getStatus() == PosSessionStatus.OPEN || s.getClosedAt() == null || s.getId() == null) {
            return null;
        }
        long count = invoices.countLateSyncedByPosSession(s.getCompanyId(), s.getId(), s.getClosedAt());
        if (count <= 0) {
            return null;
        }
        BigDecimal gross = Objects.requireNonNullElse(
                invoices.sumLateSyncedGrossByPosSession(s.getCompanyId(), s.getId(), s.getClosedAt()),
                BigDecimal.ZERO);
        BigDecimal cash = Objects.requireNonNullElse(
                tenderPayments.sumLateSyncedCashByPosSession(s.getCompanyId(), s.getId(),
                        s.getClosedAt()),
                BigDecimal.ZERO);
        BigDecimal adjusted = s.getVarianceAmount() == null ? null
                : s.getVarianceAmount().subtract(cash);
        return new com.erp.modules.sales.domain.dto.LateSyncedSalesDto(count, gross, cash, adjusted);
    }

    /** List rows pass no late sales and no counts: one more read per row is not worth it there. */
    private PosSessionDto toDto(PosSession s, SessionLabels labels, SettleView view,
                                com.erp.modules.sales.domain.dto.LateSyncedSalesDto lateSales,
                                List<PosSessionCountDto> counts,
                                List<SessionCountWarningDto> countWarnings) {
        boolean shown = view.maySettle();
        return new PosSessionDto(s.getId(), s.getUid(), s.getCompanyId(),
                s.getBranchId(), labels.branchName(s.getBranchId()),
                s.getPosTillId(), labels.tillName(s.getPosTillId()),
                s.getCashierId(), labels.cashierName(s.getCashierId()),
                s.getSessionNumber(), s.getStatus(),
                s.getOpenedAt() == null ? null : s.getOpenedAt().toString(),
                s.getClosedAt() == null ? null : s.getClosedAt().toString(),
                s.getReconciledAt() == null ? null : s.getReconciledAt().toString(),
                s.getOpeningFloatAmount(), s.getCountedCashAmount(),
                shown ? s.getExpectedCashAmount() : null, shown ? s.getVarianceAmount() : null,
                s.getVarianceJournalId(), s.getNotes(), shown ? lateSales : blind(lateSales),
                labels.safeName(s.getPosTillId()), s.getVarianceReason(),
                s.getReconciledBy() == null ? null : labels.cashierName(s.getReconciledBy()),
                shown ? counts : PosSessionCountDto.blind(counts),
                shown && view.rules() != null
                        ? Boolean.valueOf(s.getStatus() == PosSessionStatus.CLOSED
                                && aboveTolerance(s, view.rules())) : null,
                view.rules() != null && view.rules().countByDenomination(), countWarnings);
    }

    // ---- who/where labels (UAT, 2026-08) ---------------------------------------

    /**
     * Resolves the cashier, till and branch NAMES for a set of sessions in a fixed number of reads.
     *
     * <p><b>Why this exists.</b> A session, an X-read and a Z-read used to carry
     * {@code cashierId: "7"}, {@code posTillId: "1"} and {@code branchId: "1"} and no labels at all,
     * so nobody could read a shift report at a glance and every review meant three cross-reference
     * lookups. This is the batch shape {@code PosTillServiceImpl} already uses for
     * {@code openSessionCashierName}, extended to the till and the branch.
     *
     * <p><b>Scoping.</b> Ids are taken off session rows the caller has already passed
     * {@code assertCanActIn} for, and the till/branch reads are company-scoped finders keyed on each
     * session's OWN {@code companyId} — never a caller parameter. Grouping by company (rather than
     * assuming one) costs nothing here and means a mixed set could never borrow a name across the
     * tenant boundary. Entity PKs are globally unique, so merging the per-company maps cannot
     * collide.
     *
     * <p>Reads nothing when handed an empty collection.
     */
    private SessionLabels labelsFor(Collection<PosSession> rows) {
        if (rows.isEmpty()) {
            return SessionLabels.EMPTY;
        }

        // One IAM call for every cashier across the whole set.
        Map<Long, String> cashierNames = userLookup.displayNamesByIds(
                rows.stream()
                        .flatMap(s -> java.util.stream.Stream.of(s.getCashierId(), s.getReconciledBy()))
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet()));

        Map<Long, String> tillNames   = new LinkedHashMap<>();
        Map<Long, String> branchNames = new LinkedHashMap<>();
        Map<Long, String> safeNames   = new LinkedHashMap<>();
        rows.stream()
                .filter(s -> s.getCompanyId() != null)
                .collect(Collectors.groupingBy(PosSession::getCompanyId))
                .forEach((companyId, companyRows) -> {
                    Set<Long> tillIds = companyRows.stream()
                            .map(PosSession::getPosTillId)
                            .filter(Objects::nonNull)
                            .collect(Collectors.toSet());
                    if (!tillIds.isEmpty()) {
                        tills.findByCompanyIdAndIdIn(companyId, tillIds)
                                .forEach(t -> tillNames.put(t.getId(), t.getName()));
                        if (tillCash != null) {
                            safeNames.putAll(tillCash.safeNames(companyId, tillIds));
                        }
                    }
                    // A company's branch list is a handful of rows and is the only company-scoped
                    // branch finder that already exists — cheaper than adding another one, and it
                    // covers every branch the page can mention in a single read.
                    branches.findByCompanyIdOrderByName(companyId)
                            .forEach(b -> branchNames.put(b.getId(), b.getName()));
                });

        return new SessionLabels(cashierNames, tillNames, branchNames, safeNames);
    }

    /**
     * The human labels behind a session's ids.
     *
     * <p>An unresolvable cashier falls back to {@value #UNNAMED_CASHIER} — the account was removed
     * but a person still ran that shift, and a report has to say something rather than nothing. An
     * unresolvable till or branch stays {@code null} (they are master rows that are archived, never
     * deleted, so absence means a data anomaly worth showing as "—" rather than papering over).
     * Neither ever falls back to an internal id.
     */
    private record SessionLabels(Map<Long, String> cashierNames,
                                  Map<Long, String> tillNames,
                                  Map<Long, String> branchNames,
                                  Map<Long, String> safeNames) {

        static final SessionLabels EMPTY =
                new SessionLabels(Map.of(), Map.of(), Map.of(), Map.of());

        String safeName(Long tillId) {
            return tillId == null ? null : safeNames.get(tillId);
        }

        String cashierName(Long cashierId) {
            return cashierId == null ? null : cashierNames.getOrDefault(cashierId, UNNAMED_CASHIER);
        }

        String tillName(Long tillId) {
            return tillId == null ? null : tillNames.get(tillId);
        }

        String branchName(Long branchId) {
            return branchId == null ? null : branchNames.get(branchId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public long countClosedNotReconciled(Long companyId, LocalDate from, LocalDate to) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return sessions.countByCompanyIdAndStatusAndClosedAtGreaterThanEqualAndClosedAtLessThan(
                companyId, PosSessionStatus.CLOSED,
                calendar.startOfDay(companyId, from), calendar.endOfDayExclusive(companyId, to));
    }
}
