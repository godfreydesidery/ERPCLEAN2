package com.erp.modules.sales.service;

import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDraft.LineDraft;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.gl.service.RestaurantGlAccounts;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.service.StepUpAuthService;
import com.erp.modules.iam.service.UserLookupService;
import com.erp.modules.sales.domain.dto.KeepDepositRequest;
import com.erp.modules.sales.domain.dto.PosCashMovedPayload;
import com.erp.modules.sales.domain.dto.PosPayoutDto;
import com.erp.modules.sales.domain.dto.RefundDepositRequest;
import com.erp.modules.sales.domain.dto.RestaurantReservationDto;
import com.erp.modules.sales.domain.dto.TakeDepositRequest;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.RestaurantDeposit;
import com.erp.modules.sales.domain.entity.RestaurantReservation;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.domain.enums.RestaurantDepositEntryType;
import com.erp.modules.sales.domain.enums.RestaurantReservationStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.RestaurantDepositRepository;
import com.erp.modules.sales.repository.RestaurantOrderRepository;
import com.erp.modules.sales.repository.RestaurantReservationRepository;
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
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Locks go booking first, then the shift, as they do when a bill uses a deposit, so one booking's
 * money is only ever worked out by one request at a time.
 */
@Service
@Transactional
public class RestaurantDepositServiceImpl implements RestaurantDepositService {

    private static final Logger log = LoggerFactory.getLogger(RestaurantDepositServiceImpl.class);

    /** As the database allows. */
    private static final Set<TenderType> TENDERS =
            EnumSet.of(TenderType.CASH, TenderType.MOBILE_MONEY, TenderType.CARD);
    private static final int MAX_KEY_LENGTH = 64;

    private final RestaurantReservationRepository reservations;
    private final RestaurantReservationService bookings;
    private final RestaurantDepositRepository deposits;
    private final RestaurantDepositLedger ledger;
    private final RestaurantOrderRepository orders;
    private final PosSessionRepository sessions;
    private final PosSessionService sessionService;
    private final TillCashStore tillCash;
    private final RestaurantTipStore accounts;
    private final PosTenderAccountService tenderAccounts;
    private final RestaurantGlAccounts glAccounts;
    private final GLConfigResolver glConfig;
    private final GLPostingService glPosting;
    private final CompanyRepository companies;
    private final CompanyCalendar calendar;
    private final RestaurantScope scope;
    private final PermissionResolver permissions;
    private final StepUpAuthService stepUp;
    private final UserLookupService userLookup;
    private final OutboxPublisher outbox;
    private final AuditService audit;

    RestaurantDepositServiceImpl(RestaurantReservationRepository reservations,
                                 RestaurantReservationService bookings,
                                 RestaurantDepositRepository deposits, RestaurantDepositLedger ledger,
                                 RestaurantOrderRepository orders, PosSessionRepository sessions,
                                 PosSessionService sessionService, TillCashStore tillCash,
                                 RestaurantTipStore accounts, PosTenderAccountService tenderAccounts,
                                 RestaurantGlAccounts glAccounts, GLConfigResolver glConfig,
                                 GLPostingService glPosting, CompanyRepository companies,
                                 CompanyCalendar calendar, RestaurantScope scope,
                                 PermissionResolver permissions, StepUpAuthService stepUp,
                                 UserLookupService userLookup, OutboxPublisher outbox,
                                 AuditService audit) {
        this.reservations   = reservations;
        this.bookings       = bookings;
        this.deposits       = deposits;
        this.ledger         = ledger;
        this.orders         = orders;
        this.sessions       = sessions;
        this.sessionService = sessionService;
        this.tillCash       = tillCash;
        this.accounts       = accounts;
        this.tenderAccounts = tenderAccounts;
        this.glAccounts     = glAccounts;
        this.glConfig       = glConfig;
        this.glPosting      = glPosting;
        this.companies      = companies;
        this.calendar       = calendar;
        this.scope          = scope;
        this.permissions    = permissions;
        this.stepUp         = stepUp;
        this.userLookup     = userLookup;
        this.outbox         = outbox;
        this.audit          = audit;
    }

    @Override
    public RestaurantReservationDto take(String uid, String headerKey, TakeDepositRequest req) {
        RestaurantReservation booking = lock(uid);
        String key = requireKey(headerKey, req.idempotencyKey());
        if (recorded(booking, key, RestaurantDepositEntryType.TAKEN)) {
            return bookings.get(uid);
        }
        if (!TENDERS.contains(req.tenderType())) {
            throw new IllegalArgumentException(
                    "A deposit can be taken in cash, by mobile money or by card.");
        }
        requireExpected(booking);
        PosSession session = session(booking, req.sessionUid());
        if (tillCash.lock(session) != PosSessionStatus.OPEN) {
            throw new ConflictException("This shift is closed. Open a shift to take a deposit.");
        }

        Long companyId = booking.getCompanyId();
        String depositUid = Ulid.next();
        String memo = "Deposit " + booking.getReservationNumber();
        String currency = currency(companyId);
        RestaurantTipStore.MoneyAccount account = tenderAccounts.accountFor(companyId,
                        session.getBranchId(), session.getPosTillId(), req.tenderType(),
                        req.cashBankAccountId())
                .flatMap(id -> accounts.account(companyId, id))
                .or(() -> accounts.drawerAccount(companyId))
                .orElseThrow(RestaurantDepositServiceImpl::notPosted);
        String journalUid;
        try {
            if (!glAccounts.ensure(companyId, GlConfigKey.CUSTOMER_DEPOSITS)) {
                throw new IllegalStateException("no customer deposits account");
            }
            journalUid = post(booking, depositUid, memo, account.glAccountId(),
                    glConfig.resolve(companyId, GlConfigKey.CUSTOMER_DEPOSITS).getId(),
                    req.amount(), currency);
        } catch (RuntimeException ex) {
            log.warn("Deposit GL posting failed for company={} booking={}: {}", companyId,
                    booking.getReservationNumber(), ex.toString());
            throw notPosted();
        }
        deposits.save(RestaurantDeposit.taken(depositUid, booking, session.getId(), req.tenderType(),
                account.id(), req.amount(), currency, blankToNull(req.reference()), key, journalUid,
                scope.actorId()));
        // The cash book writes the money side from the journal.
        outbox.publish(DomainEventType.POS_CASH_MOVED, DomainEventType.AGG_POS_SESSION,
                session.getId(), depositUid, companyId, session.getBranchId(),
                new PosCashMovedPayload(PosCashMovedPayload.KIND_PAYOUT, depositUid, journalUid, memo));
        audit(AuditActions.RESTAURANT_DEPOSIT_TAKE, booking, req.amount(), journalUid,
                Map.of("tenderType", req.tenderType().name(), "sessionUid", session.getUid()));
        return bookings.get(uid);
    }

    @Override
    public RestaurantReservationDto refund(String uid, String headerKey, RefundDepositRequest req) {
        RestaurantReservation booking = lock(uid);
        String key = requireKey(headerKey, req.idempotencyKey());
        if (recorded(booking, key, RestaurantDepositEntryType.REFUNDED)) {
            return bookings.get(uid);
        }
        String approver = requireAuthority(booking, req.authorisedByUid(),
                AuditActions.RESTAURANT_DEPOSIT_REFUND, "Giving a deposit back");
        BigDecimal held = requireHeld(booking);
        BigDecimal amount = req.amount() == null ? held : req.amount();
        if (amount.compareTo(held) > 0) {
            throw new ConflictException("This booking holds only "
                    + held.stripTrailingZeros().toPlainString() + " in deposits.");
        }
        PosSession session = session(booking, req.sessionUid());
        String reason = req.reason().trim();
        PosPayoutDto payout = sessionService.payDepositBack(session.getUid(), amount,
                "Deposit " + booking.getReservationNumber() + ": " + reason, approver);
        Long account = accounts.drawerAccount(booking.getCompanyId())
                .map(RestaurantTipStore.MoneyAccount::id)
                .orElseThrow(RestaurantDepositServiceImpl::notPosted);
        deposits.save(RestaurantDeposit.refunded(booking, session.getId(), account, amount,
                currency(booking.getCompanyId()), reason, userId(approver), key,
                payout.journalEntryUid(), scope.actorId()));
        audit(AuditActions.RESTAURANT_DEPOSIT_REFUND, booking, amount, payout.journalEntryUid(),
                Map.of("reason", reason, "payoutUid", payout.uid(), "sessionUid", session.getUid(),
                        "authorisedByUid", approver == null ? "" : approver));
        return bookings.get(uid);
    }

    @Override
    public RestaurantReservationDto keep(String uid, String headerKey, KeepDepositRequest req) {
        RestaurantReservation booking = lock(uid);
        String key = key(headerKey, req.idempotencyKey());
        if (key != null && recorded(booking, key, RestaurantDepositEntryType.KEPT)) {
            return bookings.get(uid);
        }
        String approver = requireAuthority(booking, req.authorisedByUid(),
                AuditActions.RESTAURANT_DEPOSIT_KEEP, "Keeping a deposit");
        if (booking.getStatus() != RestaurantReservationStatus.NO_SHOW) {
            throw new ConflictException("A deposit can only be kept when the guests did not come."
                    + " Mark the booking as a no-show first.");
        }
        BigDecimal held = requireHeld(booking);
        Long companyId = booking.getCompanyId();
        String currency = currency(companyId);
        String depositUid = Ulid.next();
        String journalUid;
        try {
            journalUid = post(booking, depositUid, "Deposit kept " + booking.getReservationNumber(),
                    glConfig.resolve(companyId, GlConfigKey.CUSTOMER_DEPOSITS).getId(),
                    glConfig.resolve(companyId, GlConfigKey.SALES_REVENUE).getId(), held, currency);
        } catch (RuntimeException ex) {
            log.warn("Kept deposit GL posting failed for company={} booking={}: {}", companyId,
                    booking.getReservationNumber(), ex.toString());
            throw notPosted();
        }
        String reason = req.reason().trim();
        deposits.save(RestaurantDeposit.kept(depositUid, booking, held, currency, reason,
                userId(approver), key, journalUid, scope.actorId()));
        audit(AuditActions.RESTAURANT_DEPOSIT_KEEP, booking, held, journalUid,
                Map.of("reason", reason, "authorisedByUid", approver == null ? "" : approver));
        return bookings.get(uid);
    }

    // ---- rules ---------------------------------------------------------------------------------

    private RestaurantReservation lock(String uid) {
        RestaurantReservation booking = reservations
                .findByCompanyIdAndUidForUpdate(scope.companyId(), uid)
                .orElseThrow(() -> new NotFoundException("Booking not found."));
        scope.assertCanActOn(booking.getCompanyId(), booking.getBranchId());
        return booking;
    }

    /** True when this key already did this to this booking; any other use of it is refused. */
    private boolean recorded(RestaurantReservation booking, String key,
                             RestaurantDepositEntryType type) {
        var earlier = deposits.findByCompanyIdAndIdempotencyKey(booking.getCompanyId(), key);
        if (earlier.isEmpty()) {
            return false;
        }
        if (!earlier.get().getRestaurantReservationId().equals(booking.getId())
                || earlier.get().getEntryType() != type) {
            throw new ConflictException("This reference was already used for another deposit entry."
                    + " Check the booking's deposits before entering it again.");
        }
        return true;
    }

    /** Guests still to come, or at the table with their bill not paid yet. */
    private void requireExpected(RestaurantReservation booking) {
        boolean open = switch (booking.getStatus()) {
            case BOOKED -> true;
            case SEATED -> orders.findByCompanyIdAndId(booking.getCompanyId(),
                    booking.getRestaurantOrderId()).filter(o -> o.getStatus().isLive()).isPresent();
            case CANCELLED, NO_SHOW -> false;
        };
        if (!open) {
            throw new ConflictException(
                    "This booking is closed, so it cannot take a deposit any more.");
        }
    }

    private PosSession session(RestaurantReservation booking, String sessionUid) {
        PosSession session = sessions.findByUid(sessionUid)
                .filter(s -> s.getCompanyId().equals(booking.getCompanyId()))
                .orElseThrow(() -> new NotFoundException("Shift not found."));
        if (!session.getBranchId().equals(booking.getBranchId())) {
            throw new ConflictException("This booking belongs to another branch. Use a till in that"
                    + " branch for its deposit.");
        }
        return session;
    }

    private BigDecimal requireHeld(RestaurantReservation booking) {
        BigDecimal held = ledger.held(booking.getCompanyId(), booking.getId());
        if (held.signum() <= 0) {
            throw new ConflictException("This booking holds no deposit.");
        }
        return held;
    }

    /** Null when the caller holds the authority, else the uid of the manager who approved. */
    private String requireAuthority(RestaurantReservation booking, String authorisedByUid,
                                    String action, String what) {
        if (permissions.hasPermission(RequestContext.get(),
                RestaurantOrderServiceImpl.VOID_PERMISSION, System.currentTimeMillis())) {
            return null;
        }
        var verdict = stepUp.verifyAuthoriserUid(authorisedByUid,
                RestaurantOrderServiceImpl.VOID_PERMISSION, booking.getCompanyId());
        if (!verdict.authorised()) {
            // Kept although the refusal rolls this transaction back.
            audit.recordIndependent(AuditEvent.of(action, "restaurant_reservations",
                    booking.getId(), booking.getUid()).detail(Map.of(
                            "outcome", "NOT_AUTHORISED",
                            "authorisedByUid", authorisedByUid == null ? "" : authorisedByUid)));
            throw new ForbiddenException(what + " needs a manager's approval. Ask a manager to approve"
                    + " it at the till, then try again.");
        }
        return verdict.authoriserUid();
    }

    // ---- helpers -------------------------------------------------------------------------------

    private String post(RestaurantReservation booking, String sourceUid, String memo, Long debit,
                        Long credit, BigDecimal amount, String currency) {
        return glPosting.post(new JournalEntryDraft(booking.getCompanyId(), booking.getBranchId(),
                calendar.today(booking.getCompanyId()), memo, JournalSourceType.CASH_DIRECT,
                sourceUid, null, scope.actorId(), List.of(
                        new LineDraft(debit, amount, BigDecimal.ZERO, currency, memo),
                        new LineDraft(credit, BigDecimal.ZERO, amount, currency, memo)))).uid();
    }

    private void audit(String action, RestaurantReservation booking, BigDecimal amount,
                       String journalUid, Map<String, Object> more) {
        Map<String, Object> detail = new LinkedHashMap<>(more);
        detail.put("amount", amount.toPlainString());
        detail.put("glEntryUid", journalUid);
        audit.record(AuditEvent.of(action, "restaurant_reservations", booking.getId(),
                booking.getUid()).detail(detail));
    }

    private Long userId(String uid) {
        return uid == null ? null : userLookup.idByUid(uid).orElse(null);
    }

    private String currency(Long companyId) {
        return companies.findScopedById(companyId).map(c -> c.getBaseCurrency()).orElse("TZS");
    }

    private static String requireKey(String header, String body) {
        String key = key(header, body);
        if (key == null) {
            throw unusableKey();
        }
        return key;
    }

    private static String key(String header, String body) {
        String key = blankToNull(header) != null ? blankToNull(header) : blankToNull(body);
        if (key != null && key.length() > MAX_KEY_LENGTH) {
            throw unusableKey();
        }
        return key;
    }

    private static IllegalArgumentException unusableKey() {
        return new IllegalArgumentException("The till did not send a usable reference for this"
                + " deposit. Try again; if it keeps happening, report it to support.");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ConflictException notPosted() {
        return new ConflictException("This deposit could not be recorded in the accounts, so nothing"
                + " was saved. Ask your accountant to check the cash and customer deposits account"
                + " setup, then try again.");
    }
}
