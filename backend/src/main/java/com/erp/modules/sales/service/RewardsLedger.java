package com.erp.modules.sales.service;

import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDraft.LineDraft;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.gl.service.RewardsGlAccounts;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.sales.domain.dto.ReturnRefundSplitDto;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.domain.Ulid;
import com.erp.platform.common.money.CurrencyMinorUnits;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What happens to customer points and gift vouchers when a sale is paid, voided or returned, and
 * when they run out of time (ADR-0086). Every method joins the caller's transaction, so money is
 * never moved without the sale that moved it.
 *
 * <p>Locks are taken vouchers first, then the customer.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class RewardsLedger {

    private static final Logger log = LoggerFactory.getLogger(RewardsLedger.class);

    /** The sale, or the parts of it this ledger needs. */
    public record Sale(Long companyId, Long branchId, Long invoiceId, Long customerId,
                       String currency) {}

    /** What one return is worth and what the sale had already had returned before it. */
    public record Returned(Long returnId, String returnUid, BigDecimal gross,
                           BigDecimal grossBefore, BigDecimal invoiceGross,
                           boolean asVoucher, Long actor) {}

    private final RewardsStore store;
    private final RewardsGlAccounts accounts;
    private final GLConfigResolver glConfig;
    private final GLPostingService glPosting;
    private final CompanyRepository companies;
    private final CompanyCalendar calendar;
    private final CurrencyMinorUnits minorUnits;
    private final AuditService audit;

    public RewardsLedger(RewardsStore store, RewardsGlAccounts accounts, GLConfigResolver glConfig,
                         GLPostingService glPosting, CompanyRepository companies,
                         CompanyCalendar calendar, CurrencyMinorUnits minorUnits,
                         AuditService audit) {
        this.store = store;
        this.accounts = accounts;
        this.glConfig = glConfig;
        this.glPosting = glPosting;
        this.companies = companies;
        this.calendar = calendar;
        this.minorUnits = minorUnits;
        this.audit = audit;
    }

    // ---- paying -----------------------------------------------------------------

    /** Takes {@code amount} off a voucher for a sale. Answers what the payment row should say. */
    public String redeemVoucher(Sale sale, String code, BigDecimal amount) {
        RewardsStore.Settings settings = store.settings(sale.companyId());
        if (!settings.vouchersEnabled()) {
            throw refused("Gift vouchers are not switched on for this business.",
                    "VOUCHERS_NOT_ENABLED");
        }
        requireBaseCurrency(sale);
        requireWhole(amount, sale.currency());
        RewardsStore.Voucher v = store
                .lockVoucherByHash(sale.companyId(), VoucherCodes.hash(code))
                .orElseThrow(() -> refused("No voucher has that code. Check it and try again.",
                        "VOUCHER_NOT_FOUND"));
        requireUsable(v);
        if (amount.compareTo(v.balance()) > 0) {
            throw refused("This voucher has " + plain(v.balance()) + " " + v.currency()
                    + " left. Take that much from it and the rest another way.",
                    "VOUCHER_BALANCE_TOO_LOW");
        }
        requireAccount(sale.companyId(), GlConfigKey.VOUCHERS_PAYABLE);
        store.setVoucher(v, v.balance().subtract(amount), v.status(), v.expiresOn(), actor());
        store.addVoucherEntry(v, sale.branchId(), RewardsStore.VoucherEntry.of("USED", amount)
                .onSale(sale.invoiceId(), null), actor());
        return "****" + v.last4();
    }

    public void requireUsable(RewardsStore.Voucher v) {
        if ("CANCELLED".equals(v.status())) {
            throw refused("This voucher has been cancelled.", "VOUCHER_CANCELLED");
        }
        if (v.expiredOn(calendar.today(v.companyId()))) {
            throw refused("This voucher has expired.", "VOUCHER_EXPIRED");
        }
    }

    /**
     * Pays {@code amount} of a sale with the customer's points. A sale takes one points payment,
     * so the caller adds several together first.
     */
    public void usePoints(Sale sale, BigDecimal amount) {
        RewardsStore.Settings settings = store.settings(sale.companyId());
        if (!settings.pointsEnabled()) {
            throw refused("Customer points are not switched on for this business.",
                    "POINTS_NOT_ENABLED");
        }
        requireBaseCurrency(sale);
        requireWhole(amount, sale.currency());
        RewardsStore.Member member = member(sale)
                .orElseThrow(() -> refused("Choose the customer before paying with points.",
                        "POINTS_CUSTOMER_REQUIRED"));
        BigDecimal[] count = amount.divideAndRemainder(settings.pointValue());
        if (count[1].signum() != 0) {
            throw refused("Each point is worth " + plain(settings.pointValue()) + " "
                    + sale.currency() + ". Enter a whole number of points.", "NOT_ENOUGH_POINTS");
        }
        int points = count[0].intValueExact();
        lapseIfDue(member, sale.branchId(), settings);
        int held = store.member(sale.companyId(), member.id()).map(RewardsStore.Member::points)
                .orElse(0);
        if (held < settings.minPointsToUse()) {
            throw refused("Points can be used once the customer has " + settings.minPointsToUse()
                    + ". This customer has " + held + ".", "NOT_ENOUGH_POINTS");
        }
        requireAccount(sale.companyId(), GlConfigKey.POINTS_PAYABLE);
        if (!store.movePoints(sale.companyId(), member.id(), -points, false)) {
            throw refused("The customer does not have enough points. Check the balance again.",
                    "NOT_ENOUGH_POINTS");
        }
        store.addPointEntry(sale.companyId(), sale.branchId(), member.id(), "USED", -points, amount,
                sale.currency(), sale.invoiceId(), null, null, null, actor());
    }

    // ---- earning ----------------------------------------------------------------

    /**
     * Gives a named customer the points for the money they paid. Never stops a sale for want of an
     * account: without one the points are not given.
     */
    public int earn(Sale sale, BigDecimal moneyPaid) {
        RewardsStore.Settings settings = store.settings(sale.companyId());
        if (!settings.pointsEnabled() || moneyPaid.signum() <= 0
                || !baseCurrency(sale.companyId()).equals(sale.currency())) {
            return 0;
        }
        RewardsStore.Member member = member(sale).orElse(null);
        if (member == null) {
            return 0;
        }
        int points = moneyPaid.divide(settings.spendPerPoint(), 0, RoundingMode.DOWN).intValue();
        if (points <= 0) {
            return 0;
        }
        if (!accounts.ensure(sale.companyId(), GlConfigKey.POINTS_PAYABLE)
                || !accounts.ensure(sale.companyId(), GlConfigKey.LOYALTY_EXPENSE)) {
            log.warn("No points given on a sale of company {}: the points accounts are not set up.",
                    sale.companyId());
            return 0;
        }
        lapseIfDue(member, sale.branchId(), settings);
        BigDecimal value = settings.pointValue().multiply(BigDecimal.valueOf(points));
        String journal = journal(sale.companyId(), sale.branchId(), "Customer points earned",
                GlConfigKey.LOYALTY_EXPENSE, GlConfigKey.POINTS_PAYABLE, value);
        store.movePoints(sale.companyId(), member.id(), points, true);
        store.addPointEntry(sale.companyId(), sale.branchId(), member.id(), "EARNED", points, value,
                sale.currency(), sale.invoiceId(), null, null, journal, actor());
        return points;
    }

    /** A named customer's points while the scheme is on, else null. */
    @Transactional(propagation = Propagation.SUPPORTS)
    public Integer balance(Long companyId, Long customerId) {
        if (customerId == null || !store.settings(companyId).pointsEnabled()) {
            return null;
        }
        return store.member(companyId, customerId).filter(m -> !m.walkIn())
                .map(RewardsStore.Member::points).orElse(null);
    }

    /** Points this sale earned, or 0. */
    @Transactional(propagation = Propagation.SUPPORTS)
    public int earnedOn(Long companyId, Long invoiceId) {
        return store.pointsOnSale(companyId, invoiceId, "EARNED");
    }

    // ---- voiding ----------------------------------------------------------------

    /**
     * Undoes a voided sale: vouchers and points used on it are given back and points it earned are
     * taken back, even when that leaves the customer below zero. The money side of what was used is
     * reversed with the sale's own journal.
     */
    public void onVoided(Sale sale) {
        for (RewardsStore.VoucherSpend spend
                : store.spentOnSale(sale.companyId(), sale.invoiceId())) {
            giveBack(sale, spend, spend.amount(), null);
        }
        if (sale.customerId() == null) {
            return;
        }
        int used = -store.pointsOnSale(sale.companyId(), sale.invoiceId(), "USED");
        if (used > 0) {
            store.movePoints(sale.companyId(), sale.customerId(), used, true);
            store.addPointEntry(sale.companyId(), sale.branchId(), sale.customerId(), "GIVEN_BACK",
                    used, valueOf(sale.companyId(), used), sale.currency(), sale.invoiceId(), null,
                    null, null, actor());
        }
        int earned = store.pointsOnSale(sale.companyId(), sale.invoiceId(), "EARNED");
        if (earned > 0) {
            takeBack(sale, earned, null);
        }
    }

    // ---- returning --------------------------------------------------------------

    /**
     * Decides where the money of a return goes: back onto the vouchers that paid, then back to
     * points, then cash or, when asked and allowed, a new refund voucher. Points earned on the
     * returned goods are taken back.
     */
    public ReturnRefundSplitDto refund(Sale sale, Returned ret) {
        BigDecimal left = ret.gross();
        BigDecimal toVoucher = BigDecimal.ZERO;
        for (RewardsStore.VoucherSpend spend
                : store.spentOnSale(sale.companyId(), sale.invoiceId())) {
            BigDecimal back = spend.amount().min(left);
            if (back.signum() <= 0) {
                break;
            }
            giveBack(sale, spend, back, ret.returnId());
            toVoucher = toVoucher.add(back);
            left = left.subtract(back);
        }

        BigDecimal toPoints = givePointsBack(sale, ret, left);
        left = left.subtract(toPoints);

        String code = null;
        LocalDate codeExpires = null;
        if (ret.asVoucher() && left.signum() > 0) {
            RewardsStore.Settings settings = store.settings(sale.companyId());
            if (!settings.vouchersEnabled() || !settings.refundToVoucher()) {
                throw refused("Refunds as vouchers are not switched on for this business.",
                        "VOUCHERS_NOT_ENABLED");
            }
            requireBaseCurrency(sale);
            requireAccount(sale.companyId(), GlConfigKey.VOUCHERS_PAYABLE);
            VoucherCodes.Code next = VoucherCodes.next();
            codeExpires = calendar.today(sale.companyId())
                    .plusMonths(settings.voucherExpiryMonths());
            String uid = Ulid.next();
            Long id = store.insertVoucher(uid, sale.companyId(), sale.branchId(), next.hash(),
                    next.last4(), "REFUND", sale.customerId(), left, sale.currency(), codeExpires,
                    ret.actor());
            RewardsStore.Voucher v = store.lockVoucher(sale.companyId(), id).orElseThrow();
            store.addVoucherEntry(v, sale.branchId(), new RewardsStore.VoucherEntry("REFUND", left,
                    null, null, null, null, sale.invoiceId(), ret.returnId(), null, null,
                    "REFUND:" + ret.returnUid(), null), ret.actor());
            code = next.shown();
            toVoucher = toVoucher.add(left);
            left = BigDecimal.ZERO;
        }

        int takenBack = takeEarnedBack(sale, ret);
        return new ReturnRefundSplitDto(left, toVoucher, toPoints, takenBack, code, codeExpires);
    }

    /**
     * The same return request again, whose first answer was lost with the refund voucher's code in
     * it: the voucher gets a new code. Answers null when there is nothing to reissue to this user.
     */
    public String reissueRefundCode(Long companyId, String returnUid) {
        RewardsStore.Issued issued =
                store.issuedWithKey(companyId, "REFUND:" + returnUid).orElse(null);
        if (issued == null || !issued.createdBy().equals(actor())) {
            return null;
        }
        RewardsStore.Voucher v = store.lockVoucher(companyId, issued.voucherId()).orElseThrow();
        if (!store.untouched(v) || !"ACTIVE".equals(v.status())) {
            return null;
        }
        VoucherCodes.Code code = VoucherCodes.next();
        store.setCode(v, code.hash(), code.last4(), actor());
        audit.record(AuditEvent.of(AuditActions.VOUCHER_CODE_REISSUE, "gift_vouchers", v.id(),
                        v.uid())
                .detail(Map.of("last4", code.last4())));
        return code.shown();
    }

    /** The money of this return that goes back as points, giving the points back. */
    private BigDecimal givePointsBack(Sale sale, Returned ret, BigDecimal left) {
        if (sale.customerId() == null) {
            return BigDecimal.ZERO;
        }
        int used = -store.pointsOnSale(sale.companyId(), sale.invoiceId(), "USED");
        if (used <= 0 || left.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal paid = store.moneyOfPoints(sale.companyId(), sale.invoiceId(), "USED");
        BigDecimal back = store.moneyOfPoints(sale.companyId(), sale.invoiceId(), "GIVEN_BACK");
        int pointsBack = store.pointsOnSale(sale.companyId(), sale.invoiceId(), "GIVEN_BACK");
        BigDecimal money = paid.subtract(back).min(left);
        if (money.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        // Cumulative, so that several part returns give back exactly what was used.
        int points = BigDecimal.valueOf(used).multiply(back.add(money))
                .divide(paid, 0, RoundingMode.HALF_UP).intValue() - pointsBack;
        BigDecimal value = valueOf(sale.companyId(), points);
        // The return's own journal credits Points Owed with the money; this keeps it equal to the
        // whole points actually given back.
        BigDecimal rounding = money.subtract(value);
        String journal = rounding.signum() == 0 ? null
                : journal(sale.companyId(), sale.branchId(), "Customer points rounding on a return",
                        rounding.signum() > 0
                                ? GlConfigKey.POINTS_PAYABLE : GlConfigKey.LOYALTY_EXPENSE,
                        rounding.signum() > 0
                                ? GlConfigKey.LOYALTY_EXPENSE : GlConfigKey.POINTS_PAYABLE,
                        rounding.abs());
        if (points > 0) {
            store.movePoints(sale.companyId(), sale.customerId(), points, true);
            store.addPointEntry(sale.companyId(), sale.branchId(), sale.customerId(), "GIVEN_BACK",
                    points, money, sale.currency(), sale.invoiceId(), ret.returnId(), null, journal,
                    ret.actor());
        }
        return money;
    }

    private int takeEarnedBack(Sale sale, Returned ret) {
        if (sale.customerId() == null || ret.invoiceGross().signum() <= 0) {
            return 0;
        }
        int earned = store.pointsOnSale(sale.companyId(), sale.invoiceId(), "EARNED");
        if (earned <= 0) {
            return 0;
        }
        int already = -store.pointsOnSale(sale.companyId(), sale.invoiceId(), "TAKEN_BACK");
        int due = BigDecimal.valueOf(earned)
                .multiply(ret.grossBefore().add(ret.gross()).min(ret.invoiceGross()))
                .divide(ret.invoiceGross(), 0, RoundingMode.HALF_UP).intValue() - already;
        if (due <= 0) {
            return 0;
        }
        takeBack(sale, due, ret.returnId());
        return due;
    }

    private void takeBack(Sale sale, int points, Long returnId) {
        BigDecimal value = valueOf(sale.companyId(), points);
        String journal = journal(sale.companyId(), sale.branchId(), "Customer points taken back",
                GlConfigKey.POINTS_PAYABLE, GlConfigKey.LOYALTY_EXPENSE, value);
        store.movePoints(sale.companyId(), sale.customerId(), -points, true);
        store.addPointEntry(sale.companyId(), sale.branchId(), sale.customerId(), "TAKEN_BACK",
                -points, value, sale.currency(), sale.invoiceId(), returnId, null, journal, actor());
    }

    private void giveBack(Sale sale, RewardsStore.VoucherSpend spend, BigDecimal amount,
                          Long returnId) {
        RewardsStore.Voucher v =
                store.lockVoucher(sale.companyId(), spend.voucherId()).orElseThrow();
        LocalDate today = calendar.today(sale.companyId());
        boolean dead = !"ACTIVE".equals(v.status()) || v.expiresOn().isBefore(today);
        // Money given back must be spendable: a voucher that ran out of time starts again.
        LocalDate expires = dead
                ? today.plusMonths(store.settings(sale.companyId()).voucherExpiryMonths())
                : v.expiresOn();
        store.setVoucher(v, v.balance().add(amount), "ACTIVE", expires, actor());
        store.addVoucherEntry(v, sale.branchId(), RewardsStore.VoucherEntry
                .of("GIVEN_BACK", amount).onSale(sale.invoiceId(), returnId), actor());
    }

    // ---- running out ------------------------------------------------------------

    /** Lapses one customer's points when they have been idle too long. */
    public boolean lapseIfDue(RewardsStore.Member member, Long branchId,
                              RewardsStore.Settings settings) {
        Timestamp cutOff = Timestamp.from(calendar.now(member.companyId())
                .minusMonths(settings.pointsExpiryMonths()).toInstant());
        if (store.lapsedMembers(member.companyId(), cutOff, member.id()).isEmpty()) {
            return false;
        }
        lapse(member.companyId(), branchId, member.id());
        return true;
    }

    public void lapse(Long companyId, Long branchId, Long customerId) {
        int held = store.member(companyId, customerId).map(RewardsStore.Member::points).orElse(0);
        if (held <= 0 || !store.movePoints(companyId, customerId, -held, false)) {
            return;
        }
        BigDecimal value = valueOf(companyId, held);
        String journal = journal(companyId, branchId, "Customer points expired",
                GlConfigKey.POINTS_PAYABLE, GlConfigKey.LOYALTY_EXPENSE, value);
        store.addPointEntry(companyId, branchId, customerId, "EXPIRED", -held, value,
                baseCurrency(companyId), null, null, null, journal, actor());
    }

    /** Moves what is left on a voucher to income and closes it. The caller holds the row lock. */
    public void forfeit(RewardsStore.Voucher v, String type, String status, String reason) {
        BigDecimal left = v.balance();
        String journal = null;
        if (left.signum() > 0) {
            requireAccount(v.companyId(), GlConfigKey.EXPIRED_VOUCHER_INCOME);
            journal = journal(v.companyId(), v.branchId(), "Gift voucher " + status.toLowerCase()
                    + " ****" + v.last4(), GlConfigKey.VOUCHERS_PAYABLE,
                    GlConfigKey.EXPIRED_VOUCHER_INCOME, left);
        }
        store.setVoucher(v, BigDecimal.ZERO, status, v.expiresOn(), actor());
        if (left.signum() > 0) {
            store.addVoucherEntry(v, v.branchId(), new RewardsStore.VoucherEntry(type, left, null,
                    null, null, null, null, null, reason, null, null, journal), actor());
            audit.record(AuditEvent.of(AuditActions.VOUCHER_FORFEIT, "gift_vouchers", v.id(),
                            v.uid())
                    .detail(Map.of("status", status, "amount", left.toPlainString())));
        }
    }

    // ---- helpers ----------------------------------------------------------------

    public String baseCurrency(Long companyId) {
        return companies.findScopedById(companyId).map(c -> c.getBaseCurrency()).orElse("TZS");
    }

    public BigDecimal valueOf(Long companyId, int points) {
        return store.settings(companyId).pointValue().multiply(BigDecimal.valueOf(points));
    }

    private java.util.Optional<RewardsStore.Member> member(Sale sale) {
        return sale.customerId() == null ? java.util.Optional.empty()
                : store.member(sale.companyId(), sale.customerId()).filter(m -> !m.walkIn());
    }

    private void requireBaseCurrency(Sale sale) {
        if (!baseCurrency(sale.companyId()).equals(sale.currency())) {
            throw refused("Points and vouchers can only be used on a sale in "
                    + baseCurrency(sale.companyId()) + ".", null);
        }
    }

    /** No cents where the currency has none. */
    public void requireWhole(BigDecimal amount, String currency) {
        if (amount.signum() <= 0
                || amount.stripTrailingZeros().scale() > minorUnits.of(currency)) {
            throw refused("Enter an amount in whole " + currency + ".", null);
        }
    }

    public void requireAccount(Long companyId, GlConfigKey key) {
        if (!accounts.ensure(companyId, key)) {
            throw refused("The accounts for points and vouchers are not set up. Ask your "
                    + "accountant to set them up.", null);
        }
    }

    /** A journal between two of the mapped accounts, in the company's own currency. */
    public String journal(Long companyId, Long branchId, String memo, GlConfigKey debit,
                          GlConfigKey credit, BigDecimal amount) {
        requireAccount(companyId, debit);
        requireAccount(companyId, credit);
        return journal(companyId, branchId, memo,
                glConfig.resolve(companyId, debit).getId(),
                glConfig.resolve(companyId, credit).getId(), amount);
    }

    public String journal(Long companyId, Long branchId, String memo, Long debitAccountId,
                          Long creditAccountId, BigDecimal amount) {
        String currency = baseCurrency(companyId);
        return glPosting.post(new JournalEntryDraft(companyId, branchId, calendar.today(companyId),
                memo, JournalSourceType.CASH_DIRECT, Ulid.next(), null, actor(), java.util.List.of(
                        new LineDraft(debitAccountId, amount, BigDecimal.ZERO, currency, memo),
                        new LineDraft(creditAccountId, BigDecimal.ZERO, amount, currency, memo))))
                .uid();
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static PosSaleFlowException refused(String message, String code) {
        return PosSaleFlowException.rejected(message, code);
    }

    private static Long actor() {
        RequestContext.Principal p = RequestContext.get();
        return p == null ? null : p.userId();
    }
}
