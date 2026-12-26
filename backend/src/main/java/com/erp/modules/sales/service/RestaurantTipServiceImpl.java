package com.erp.modules.sales.service;

import com.erp.modules.gl.domain.enums.PeriodStatus;
import com.erp.modules.gl.service.FiscalCalendarService;

import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDraft.LineDraft;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.gl.service.RestaurantGlAccounts;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.service.StepUpAuthService;
import com.erp.modules.sales.domain.dto.AddRestaurantTipRequest;
import com.erp.modules.sales.domain.dto.PosCashMovedPayload;
import com.erp.modules.sales.domain.dto.RestaurantTipDto;
import com.erp.modules.sales.domain.dto.RestaurantTipRequest;
import com.erp.modules.sales.domain.dto.VoidRestaurantTipRequest;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.RestaurantOrder;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.PosExpenseIdempotencyRepository;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.RestaurantOrderRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.Ulid;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RestaurantTipServiceImpl implements RestaurantTipService {

    private static final Logger log = LoggerFactory.getLogger(RestaurantTipServiceImpl.class);

    /** As the database allows. */
    private static final Set<TenderType> TENDERS =
            EnumSet.of(TenderType.CASH, TenderType.MOBILE_MONEY, TenderType.CARD);

    /** Tip keys share the till's cash movement keys (VARCHAR(80)); the prefix keeps them apart. */
    private static final String KEY = "TIP:";
    private static final int MAX_KEY_LENGTH = 80;

    private final RestaurantOrderRepository orders;
    private final PosSessionRepository sessions;
    private final PosExpenseIdempotencyRepository keys;
    private final RestaurantTipStore tips;
    private final TillCashStore tillCash;
    private final PosTenderAccountService tenderAccounts;
    private final RestaurantGlAccounts glAccounts;
    private final GLConfigResolver glConfig;
    private final GLPostingService glPosting;
    private final CompanyRepository companies;
    private final CompanyCalendar calendar;
    private final RestaurantScope scope;
    private final PermissionResolver permissions;
    private final StepUpAuthService stepUp;
    private final OutboxPublisher outbox;
    private final FiscalCalendarService fiscalCalendar;
    private final AuditService audit;

    RestaurantTipServiceImpl(RestaurantOrderRepository orders, PosSessionRepository sessions,
                             PosExpenseIdempotencyRepository keys, RestaurantTipStore tips,
                             TillCashStore tillCash, PosTenderAccountService tenderAccounts,
                             RestaurantGlAccounts glAccounts, GLConfigResolver glConfig,
                             GLPostingService glPosting, CompanyRepository companies,
                             CompanyCalendar calendar, RestaurantScope scope,
                             PermissionResolver permissions, StepUpAuthService stepUp,
                             OutboxPublisher outbox, AuditService audit,
                             FiscalCalendarService fiscalCalendar) {
        this.fiscalCalendar = fiscalCalendar;
        this.orders = orders;
        this.sessions = sessions;
        this.keys = keys;
        this.tips = tips;
        this.tillCash = tillCash;
        this.tenderAccounts = tenderAccounts;
        this.glAccounts = glAccounts;
        this.glConfig = glConfig;
        this.glPosting = glPosting;
        this.companies = companies;
        this.calendar = calendar;
        this.scope = scope;
        this.permissions = permissions;
        this.stepUp = stepUp;
        this.outbox = outbox;
        this.audit = audit;
    }

    // ---- taking a tip ------------------------------------------------------------------

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordWithPayment(RestaurantOrder order, PosSession session,
                                  List<RestaurantTipRequest> given) {
        if (given == null || given.isEmpty()) {
            return;
        }
        requireOpen(session);
        given.forEach(t -> record(order, session, t, null));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordWithOfflineSale(RestaurantOrder order, PosSession session,
                                      List<RestaurantTipRequest> given, Instant takenAt,
                                      boolean intoClosedShift) {
        if (given == null || given.isEmpty()) {
            return;
        }
        // Locked either way, so a shift cannot close between the check and the tip.
        PosSessionStatus status = tillCash.lock(session);
        if (!intoClosedShift) {
            requireOpen(status);
        }
        given.forEach(t -> record(order, session, t, takenAt));
    }

    @Override
    public RestaurantTipDto add(String orderUid, String idempotencyKey, AddRestaurantTipRequest req) {
        RestaurantOrder order = order(orderUid);
        PosSession session = sessions.findByUid(req.sessionUid())
                .filter(s -> s.getCompanyId().equals(order.getCompanyId()))
                .orElseThrow(() -> new NotFoundException("Shift not found."));
        if (!session.getBranchId().equals(order.getBranchId())) {
            throw new ConflictException(
                    "This order belongs to another branch. Take the tip on a till in that branch.");
        }
        if (order.getStatus() == RestaurantOrderStatus.CANCELLED) {
            throw new ConflictException("This order was cancelled.");
        }
        PosSessionStatus status = tillCash.lock(session);
        String key = key(idempotencyKey);
        if (key != null && keys.tryReserve(order.getCompanyId(), session.getId(), key) == 0) {
            return keys.findByCompanyIdAndIdemKey(order.getCompanyId(), key)
                    .flatMap(k -> tips.byUid(order.getCompanyId(), k.getPayoutUid()))
                    .filter(t -> t.orderUid().equals(order.getUid()))
                    .orElseThrow(() -> new ConflictException(
                            "This tip was already recorded. Check the order's tips."));
        }
        requireOpen(status);
        String uid = record(order, session, req.tip(), null);
        if (key != null) {
            keys.stampPayoutUid(order.getCompanyId(), key, uid);
        }
        return get(order.getCompanyId(), uid);
    }

    /** One tip and its journal; the shift is locked. {@code takenAt} null = taken now. */
    private String record(RestaurantOrder order, PosSession session, RestaurantTipRequest tip,
                          Instant takenAt) {
        if (!TENDERS.contains(tip.tenderType())) {
            throw new IllegalArgumentException(
                    "A tip can be given in cash, by mobile money or by card.");
        }
        Long companyId = order.getCompanyId();
        String uid = Ulid.next();
        String currency = companies.findScopedById(companyId).map(c -> c.getBaseCurrency())
                .orElse("TZS");
        RestaurantTipStore.MoneyAccount account = moneyAccount(session, tip);
        String memo = "Tip " + order.getOrderNumber();
        String journalUid;
        try {
            if (!glAccounts.ensure(companyId, GlConfigKey.TIPS_PAYABLE)) {
                throw new IllegalStateException("no tips account");
            }
            Long owed = glConfig.resolve(companyId, GlConfigKey.TIPS_PAYABLE).getId();
            journalUid = glPosting.post(new JournalEntryDraft(companyId, session.getBranchId(),
                    journalDate(companyId, takenAt), memo, JournalSourceType.CASH_DIRECT, uid, null,
                    scope.actorId(), List.of(
                            new LineDraft(account.glAccountId(), tip.amount(), BigDecimal.ZERO,
                                    currency, memo),
                            new LineDraft(owed, BigDecimal.ZERO, tip.amount(), currency,
                                    memo)))).uid();
        } catch (RuntimeException ex) {
            log.warn("Tip GL posting failed for company={} order={}: {}", companyId,
                    order.getOrderNumber(), ex.toString());
            throw notPosted();
        }
        Long waiterId = order.currentWaiter();
        tips.save(uid, session, order.getId(), waiterId, tip.tenderType(), account, tip.amount(),
                currency, blankToNull(tip.reference()), journalUid, scope.actorId(), takenAt);
        publish(session, uid, journalUid, memo);
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_TIP_ADD, "restaurant_orders",
                order.getId(), order.getUid()).detail(Map.of(
                        "tipUid", uid,
                        "waiterId", String.valueOf(waiterId),
                        "tenderType", tip.tenderType().name(),
                        "amount", tip.amount().toPlainString(),
                        "glEntryUid", journalUid)));
        return uid;
    }

    /** The day the tip was paid; today when that day's accounting period is already closed. */
    private LocalDate journalDate(Long companyId, Instant takenAt) {
        LocalDate today = calendar.today(companyId);
        if (takenAt == null) {
            return today;
        }
        LocalDate paid = calendar.dateOf(companyId, takenAt);
        boolean closed = fiscalCalendar.listPeriods(companyId).stream()
                .anyMatch(p -> !paid.isBefore(p.startDate()) && !paid.isAfter(p.endDate())
                        && p.status() == PeriodStatus.CLOSED);
        return closed ? today : paid;
    }

    /** The account a sale paid the same way at this till would go to; the drawer's when none is set. */
    private RestaurantTipStore.MoneyAccount moneyAccount(PosSession session,
                                                         RestaurantTipRequest tip) {
        Long companyId = session.getCompanyId();
        return tenderAccounts.accountFor(companyId, session.getBranchId(), session.getPosTillId(),
                        tip.tenderType(), tip.cashBankAccountId())
                .flatMap(id -> tips.account(companyId, id))
                .or(() -> tips.drawerAccount(companyId))
                .orElseThrow(RestaurantTipServiceImpl::notPosted);
    }

    // ---- reading and voiding ---------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<RestaurantTipDto> list(String orderUid) {
        RestaurantOrder order = order(orderUid);
        return tips.ofOrder(order.getCompanyId(), order.getId());
    }

    /**
     * Only while the shift that took it is open: afterwards its cash has been counted with the tip
     * in it, and taking the tip away would leave the drawer unexplained.
     */
    @Override
    public RestaurantTipDto cancel(String tipUid, VoidRestaurantTipRequest req) {
        Long companyId = scope.companyId();
        RestaurantTipStore.Tip tip = tips.find(companyId, tipUid)
                .orElseThrow(() -> new NotFoundException("Tip not found."));
        scope.assertCanActOn(companyId, tip.branchId());
        if (tip.voided()) {
            return get(companyId, tipUid);
        }
        String approver = requireVoidAuthority(companyId, tip, req.authorisedByUid());
        PosSession session = sessions.findByCompanyIdAndId(companyId, tip.sessionId())
                .orElseThrow(() -> new NotFoundException("Shift not found."));
        if (tillCash.lock(session) != PosSessionStatus.OPEN) {
            throw new ConflictException("The shift that took this tip is closed, so the tip can no"
                    + " longer be cancelled.");
        }
        tips.lockWaiter(tip.waiterId());
        String reason = req.reason().trim();
        // Marked first: a void running at the same time has already ended, having done all of this.
        if (!tips.markVoided(companyId, tip.id(), reason, scope.actorId())) {
            return get(companyId, tipUid);
        }
        if (tips.unpaid(companyId, tip.branchId(), tip.waiterId()).signum() < 0) {
            throw new ConflictException("This tip was already paid to the waiter, so it cannot be"
                    + " cancelled.");
        }
        String journalUid;
        try {
            journalUid = glPosting.postReversal(tip.journalUid(), calendar.today(companyId),
                    JournalSourceType.CASH_DIRECT, tip.uid(), scope.actorId(), reason).uid();
        } catch (RuntimeException ex) {
            log.warn("Tip GL reversal failed for company={} tip={}: {}", companyId, tip.uid(),
                    ex.toString());
            throw new ConflictException("This tip could not be cancelled in the accounts, so nothing"
                    + " was changed. Ask your accountant to check the accounts setup, then try"
                    + " again.");
        }
        // The cash book writes one row per source, so the reversal goes under its own journal.
        publish(session, journalUid, journalUid, "Tip cancelled");
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_TIP_VOID, "restaurant_tips", tip.id(),
                tip.uid()).detail(Map.of(
                        "amount", tip.amount().toPlainString(),
                        "reason", reason,
                        "glEntryUid", journalUid,
                        "authorisedByUid", approver == null ? "" : approver)));
        return get(companyId, tipUid);
    }

    /** Null when the caller may void themselves, else the uid of the manager who approved. */
    private String requireVoidAuthority(Long companyId, RestaurantTipStore.Tip tip,
                                        String authorisedByUid) {
        if (permissions.hasPermission(RequestContext.get(),
                RestaurantOrderServiceImpl.VOID_PERMISSION, System.currentTimeMillis())) {
            return null;
        }
        var verdict = stepUp.verifyAuthoriserUid(authorisedByUid,
                RestaurantOrderServiceImpl.VOID_PERMISSION, companyId);
        if (!verdict.authorised()) {
            // Kept although the refusal rolls this transaction back.
            audit.recordIndependent(AuditEvent.of(AuditActions.RESTAURANT_TIP_VOID,
                    "restaurant_tips", tip.id(), tip.uid()).detail(Map.of(
                            "outcome", "NOT_AUTHORISED",
                            "authorisedByUid", authorisedByUid == null ? "" : authorisedByUid)));
            throw new ForbiddenException("Cancelling a tip needs a manager's approval. Ask a manager"
                    + " to approve it at the till, then try again.");
        }
        return verdict.authoriserUid();
    }

    // ---- helpers ------------------------------------------------------------------------------

    private RestaurantOrder order(String uid) {
        RestaurantOrder order = orders.findByCompanyIdAndUid(scope.companyId(), uid)
                .orElseThrow(() -> new NotFoundException("Order not found."));
        scope.assertCanActOn(order.getCompanyId(), order.getBranchId());
        return order;
    }

    private RestaurantTipDto get(Long companyId, String uid) {
        return tips.byUid(companyId, uid)
                .orElseThrow(() -> new NotFoundException("Tip not found."));
    }

    private void requireOpen(PosSession session) {
        requireOpen(tillCash.lock(session));
    }

    private static void requireOpen(PosSessionStatus status) {
        if (status != PosSessionStatus.OPEN) {
            throw new ConflictException("This shift is closed. Open a shift to take a tip.");
        }
    }

    /** The cash book writes the money side from the journal; its direction gives in or out. */
    private void publish(PosSession session, String sourceUid, String journalUid, String memo) {
        outbox.publish(DomainEventType.POS_CASH_MOVED, DomainEventType.AGG_POS_SESSION,
                session.getId(), sourceUid, session.getCompanyId(), session.getBranchId(),
                new PosCashMovedPayload(PosCashMovedPayload.KIND_PAYOUT, sourceUid, journalUid, memo));
    }

    private static String key(String raw) {
        String key = blankToNull(raw);
        if (key == null) {
            return null;
        }
        if (KEY.length() + key.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException("The till did not send a usable reference for this tip."
                    + " Try again; if it keeps happening, report it to support.");
        }
        return KEY + key;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ConflictException notPosted() {
        return new ConflictException("The tip could not be recorded in the accounts, so nothing was"
                + " saved. Ask your accountant to check the cash and tips account setup, then try"
                + " again.");
    }
}
