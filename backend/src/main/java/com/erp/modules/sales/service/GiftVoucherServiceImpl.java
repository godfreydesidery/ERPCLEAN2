package com.erp.modules.sales.service;

import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.sales.domain.dto.PosCashMovedPayload;
import com.erp.modules.sales.domain.dto.SellVoucherRequest;
import com.erp.modules.sales.domain.dto.SoldVoucherDto;
import com.erp.modules.sales.domain.dto.VoucherCheckDto;
import com.erp.modules.sales.domain.dto.VoucherRowDto;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.Ulid;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Selling a voucher is not a sale: money in, and the same amount owed until it is used. */
@Service
@Transactional
public class GiftVoucherServiceImpl implements GiftVoucherService {

    private static final Set<TenderType> TENDERS =
            EnumSet.of(TenderType.CASH, TenderType.MOBILE_MONEY, TenderType.CARD);
    private static final int MAX_KEY_LENGTH = 64;

    private final RewardsStore store;
    private final RewardsLedger ledger;
    private final PosSessionRepository sessions;
    private final TillCashStore tillCash;
    private final RestaurantTipStore accounts;
    private final PosTenderAccountService tenderAccounts;
    private final GLConfigResolver glConfig;
    private final CompanyCalendar calendar;
    private final ScopeGuard scopeGuard;
    private final OutboxPublisher outbox;
    private final AuditService audit;

    GiftVoucherServiceImpl(RewardsStore store, RewardsLedger ledger, PosSessionRepository sessions,
                           TillCashStore tillCash, RestaurantTipStore accounts,
                           PosTenderAccountService tenderAccounts, GLConfigResolver glConfig,
                           CompanyCalendar calendar, ScopeGuard scopeGuard, OutboxPublisher outbox,
                           AuditService audit) {
        this.store = store;
        this.ledger = ledger;
        this.sessions = sessions;
        this.tillCash = tillCash;
        this.accounts = accounts;
        this.tenderAccounts = tenderAccounts;
        this.glConfig = glConfig;
        this.calendar = calendar;
        this.scopeGuard = scopeGuard;
        this.outbox = outbox;
        this.audit = audit;
    }

    @Override
    public SoldVoucherDto sell(String idempotencyKey, SellVoucherRequest req) {
        String key = idempotencyKey == null ? "" : idempotencyKey.trim();
        if (key.isEmpty() || key.length() > MAX_KEY_LENGTH || key.startsWith("REFUND:")) {
            throw new IllegalArgumentException("Please try selling the voucher again.");
        }
        PosSession session = sessions.findByUid(req.sessionUid())
                .orElseThrow(() -> new NotFoundException("Shift not found."));
        Long companyId = session.getCompanyId();
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        store.lockKey(companyId, key);
        RewardsStore.Issued earlier = store.issuedWithKey(companyId, key).orElse(null);
        if (earlier != null) {
            return reissue(companyId, earlier);
        }

        RewardsStore.Settings settings = store.settings(companyId);
        if (!settings.vouchersEnabled()) {
            throw PosSaleFlowException.rejected(
                    "Gift vouchers are not switched on for this business.", "VOUCHERS_NOT_ENABLED");
        }
        if (!TENDERS.contains(req.tenderType())) {
            throw new IllegalArgumentException(
                    "A voucher can be paid for in cash, by mobile money or by card.");
        }
        String currency = ledger.baseCurrency(companyId);
        ledger.requireWhole(req.amount(), currency);
        if (req.customerId() != null && store.member(companyId, req.customerId()).isEmpty()) {
            throw new NotFoundException("Customer not found.");
        }
        if (tillCash.lock(session) != PosSessionStatus.OPEN) {
            throw new ConflictException("This shift is closed. Open a shift to sell a voucher.");
        }
        RestaurantTipStore.MoneyAccount account = tenderAccounts.accountFor(companyId,
                        session.getBranchId(), session.getPosTillId(), req.tenderType(), null)
                .flatMap(id -> accounts.account(companyId, id))
                .or(() -> accounts.drawerAccount(companyId))
                .orElseThrow(() -> new ConflictException(
                        "No cash account is set up to take this money. Ask your accountant."));
        ledger.requireAccount(companyId, GlConfigKey.VOUCHERS_PAYABLE);

        VoucherCodes.Code code = VoucherCodes.next();
        String uid = Ulid.next();
        LocalDate expires = calendar.today(companyId).plusMonths(settings.voucherExpiryMonths());
        Long actor = RequestContext.get().userId();
        Long id = store.insertVoucher(uid, companyId, session.getBranchId(), code.hash(),
                code.last4(), "GIFT", req.customerId(), req.amount(), currency, expires, actor);
        RewardsStore.Voucher voucher = store.lockVoucher(companyId, id).orElseThrow();
        String memo = "Gift voucher sold ****" + code.last4();
        String journal = ledger.journal(companyId, session.getBranchId(), memo,
                account.glAccountId(),
                glConfig.resolve(companyId, GlConfigKey.VOUCHERS_PAYABLE).getId(), req.amount());
        String reference = req.reference() == null || req.reference().isBlank()
                ? null : req.reference().trim();
        store.addVoucherEntry(voucher, session.getBranchId(), new RewardsStore.VoucherEntry("SOLD",
                req.amount(), session.getId(), req.tenderType().name(), account.id(), reference,
                null, null, null, null, key, journal), actor);
        moved(session.getId(), companyId, session.getBranchId(), uid, journal, memo);
        audit.record(AuditEvent.of(AuditActions.VOUCHER_SELL, "gift_vouchers", id, uid)
                .detail(Map.of("amount", req.amount().toPlainString(),
                        "tenderType", req.tenderType().name(),
                        "last4", code.last4(), "sessionUid", session.getUid())));
        return new SoldVoucherDto(uid, code.shown(), code.last4(), req.amount(), req.amount(),
                currency, expires, "ACTIVE");
    }

    /**
     * The same request again, whose first answer was lost with the code in it. The voucher stands;
     * it gets a new code and the earlier one stops working.
     */
    private SoldVoucherDto reissue(Long companyId, RewardsStore.Issued earlier) {
        RewardsStore.Voucher v = store.lockVoucher(companyId, earlier.voucherId()).orElseThrow();
        Long actor = RequestContext.get().userId();
        if (!earlier.createdBy().equals(actor) || !store.untouched(v)
                || !"ACTIVE".equals(v.status())) {
            throw new ConflictException("This voucher has already been sold. Ask a manager to "
                    + "check it in the voucher list.");
        }
        VoucherCodes.Code code = VoucherCodes.next();
        store.setCode(v, code.hash(), code.last4(), actor);
        audit.record(AuditEvent.of(AuditActions.VOUCHER_CODE_REISSUE, "gift_vouchers", v.id(),
                        v.uid())
                .detail(Map.of("last4", code.last4())));
        return new SoldVoucherDto(v.uid(), code.shown(), code.last4(), v.initialAmount(),
                v.balance(), v.currency(), v.expiresOn(), v.status());
    }

    @Override
    @Transactional(readOnly = true)
    public VoucherCheckDto check(String code) {
        Long companyId = RequestContext.get().companyId();
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        RewardsStore.Voucher v = store.voucherByHash(companyId, VoucherCodes.hash(code))
                .orElseThrow(() -> PosSaleFlowException.rejected(
                        "No voucher has that code. Check it and try again.", "VOUCHER_NOT_FOUND"));
        String status = "ACTIVE".equals(v.status()) && v.expiredOn(calendar.today(companyId))
                ? "EXPIRED" : v.status();
        return new VoucherCheckDto(v.last4(), v.balance(), v.currency(), v.expiresOn(), status);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<VoucherRowDto> list(Long companyId, String status, String q, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        String s = blankToNull(status);
        String find = blankToNull(q);
        return new PageImpl<>(
                store.voucherRows(companyId, s, find, pageable.getPageSize(), pageable.getOffset()),
                pageable, store.countVouchers(companyId, s, find));
    }

    @Override
    public VoucherRowDto cancel(String uid, String reason) {
        RewardsStore.Voucher found = store.voucherByUid(uid)
                .orElseThrow(() -> new NotFoundException("Voucher not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), found.companyId());
        Long companyId = found.companyId();
        // The shift first, then the voucher, as selling does.
        RewardsStore.OpenSale sale = store.soldInOpenShift(found).orElse(null);
        PosSession session = sale == null ? null
                : sessions.findByCompanyIdAndId(companyId, sale.sessionId()).orElseThrow();
        boolean shiftOpen = session != null && tillCash.lock(session) == PosSessionStatus.OPEN;
        RewardsStore.Voucher v = store.lockVoucher(companyId, found.id()).orElseThrow();
        if (!"ACTIVE".equals(v.status()) || v.balance().signum() == 0) {
            throw new ConflictException("This voucher has nothing left to cancel.");
        }
        BigDecimal cashBack = BigDecimal.ZERO;
        String why = reason.trim();
        Long actor = RequestContext.get().userId();
        if (shiftOpen && store.untouched(v)) {
            // Sold by mistake in a shift still being counted: the money goes back.
            cashBack = v.balance();
            Long account = accounts.account(companyId, sale.accountId())
                    .map(RestaurantTipStore.MoneyAccount::glAccountId)
                    .orElseThrow(() -> new ConflictException(
                            "The account this voucher was paid into is no longer open."));
            String memo = "Gift voucher cancelled ****" + v.last4();
            String journal = ledger.journal(companyId, sale.branchId(), memo,
                    glConfig.resolve(companyId, GlConfigKey.VOUCHERS_PAYABLE).getId(), account,
                    cashBack);
            store.setVoucher(v, BigDecimal.ZERO, "CANCELLED", v.expiresOn(), actor);
            store.addVoucherEntry(v, sale.branchId(), new RewardsStore.VoucherEntry("CANCELLED",
                    cashBack, sale.sessionId(), sale.tenderType(), sale.accountId(), null, null,
                    null, why, actor, null, journal), actor);
            moved(sale.sessionId(), companyId, sale.branchId(), v.uid(), journal, memo);
        } else {
            ledger.forfeit(v, "CANCELLED", "CANCELLED", why);
        }
        audit.record(AuditEvent.of(AuditActions.VOUCHER_CANCEL, "gift_vouchers", v.id(), v.uid())
                .detail(Map.of("reason", why, "cashRefundAmount", cashBack.toPlainString(),
                        "amount", v.balance().toPlainString())));
        VoucherRowDto row = store.voucherRows(companyId, null, v.last4(), 100, 0).stream()
                .filter(r -> r.uid().equals(v.uid()))
                .findFirst().orElseThrow();
        return new VoucherRowDto(row.uid(), row.last4(), row.kind(), row.customerName(),
                row.initialAmount(), row.balance(), row.currency(), row.expiresOn(), row.status(),
                row.createdAt(), cashBack);
    }

    /** The cash book writes the money side from the journal. */
    private void moved(Long sessionId, Long companyId, Long branchId, String uid, String journalUid,
                       String memo) {
        outbox.publish(DomainEventType.POS_CASH_MOVED, DomainEventType.AGG_POS_SESSION, sessionId,
                uid, companyId, branchId,
                new PosCashMovedPayload(PosCashMovedPayload.KIND_PAYOUT, uid, journalUid, memo));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
