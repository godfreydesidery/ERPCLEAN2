package com.erp.modules.sales.service;

import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.sales.domain.dto.AdjustPointsRequest;
import com.erp.modules.sales.domain.dto.CustomerPointsDto;
import com.erp.modules.sales.domain.dto.PosRewardsDto;
import com.erp.modules.sales.domain.dto.RewardsSettingsDto;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RewardsServiceImpl implements RewardsService {

    private final RewardsStore store;
    private final RewardsLedger ledger;
    private final CompanyRepository companies;
    private final CompanyCalendar calendar;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;

    RewardsServiceImpl(RewardsStore store, RewardsLedger ledger, CompanyRepository companies,
                       CompanyCalendar calendar, ScopeGuard scopeGuard, AuditService audit) {
        this.store = store;
        this.ledger = ledger;
        this.companies = companies;
        this.calendar = calendar;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public RewardsSettingsDto settings(String companyUid) {
        Company company = company(companyUid);
        return dto(company.getUid(), store.settings(company.getId()));
    }

    @Override
    public RewardsSettingsDto saveSettings(String companyUid, RewardsSettingsDto body) {
        Company company = company(companyUid);
        Long companyId = company.getId();
        RewardsStore.Settings old = store.settings(companyId);
        RewardsStore.Settings next = new RewardsStore.Settings(
                or(body.pointsEnabled(), old.pointsEnabled()),
                positive(or(body.spendPerPoint(), old.spendPerPoint()),
                        "The amount spent for one point"),
                positive(or(body.pointValue(), old.pointValue()), "What one point is worth"),
                within(or(body.minPointsToUse(), old.minPointsToUse()), 0, 1_000_000,
                        "The fewest points that can be used"),
                within(or(body.pointsExpiryMonths(), old.pointsExpiryMonths()), 1, 120,
                        "Months before points expire"),
                or(body.vouchersEnabled(), old.vouchersEnabled()),
                within(or(body.voucherExpiryMonths(), old.voucherExpiryMonths()), 1, 120,
                        "Months before a voucher expires"),
                or(body.refundToVoucher(), old.refundToVoucher()));
        if (next.pointValue().compareTo(old.pointValue()) != 0
                && store.anyPointsHeld(companyId)) {
            throw new ConflictException("Customers are holding points, so what one point is worth "
                    + "cannot be changed.");
        }
        if (next.pointsEnabled()) {
            ledger.requireAccount(companyId, GlConfigKey.POINTS_PAYABLE);
            ledger.requireAccount(companyId, GlConfigKey.LOYALTY_EXPENSE);
        }
        if (next.vouchersEnabled()) {
            ledger.requireAccount(companyId, GlConfigKey.VOUCHERS_PAYABLE);
            ledger.requireAccount(companyId, GlConfigKey.EXPIRED_VOUCHER_INCOME);
        }
        store.saveSettings(companyId, next, RequestContext.get().userId());
        audit.record(AuditEvent.of(AuditActions.REWARDS_SETTINGS_SAVE, "companies", companyId,
                        company.getUid())
                .detail(Map.of(
                        "pointsEnabled", next.pointsEnabled(),
                        "vouchersEnabled", next.vouchersEnabled(),
                        "refundToVoucher", next.refundToVoucher(),
                        "spendPerPoint", next.spendPerPoint().toPlainString(),
                        "pointValue", next.pointValue().toPlainString())));
        return dto(company.getUid(), next);
    }

    @Override
    public PosRewardsDto forTill(Long companyId, Long customerId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        RewardsStore.Settings s = store.settings(companyId);
        int points = 0;
        if (s.pointsEnabled() && customerId != null) {
            RewardsStore.Member member = store.member(companyId, customerId)
                    .filter(m -> !m.walkIn()).orElse(null);
            if (member != null) {
                ledger.lapseIfDue(member, RequestContext.get().branchId(), s);
                points = store.member(companyId, customerId).map(RewardsStore.Member::points)
                        .orElse(0);
            }
        }
        return new PosRewardsDto(s.pointsEnabled(), s.vouchersEnabled(), s.refundToVoucher(),
                s.spendPerPoint(), s.pointValue(), s.minPointsToUse(), points,
                value(s, points));
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerPointsDto points(String customerUid) {
        return pointsOf(member(customerUid));
    }

    @Override
    public CustomerPointsDto adjust(String customerUid, AdjustPointsRequest req) {
        RewardsStore.Member member = member(customerUid);
        Long companyId = member.companyId();
        RewardsStore.Settings s = store.settings(companyId);
        if (!s.pointsEnabled()) {
            throw new ConflictException("Customer points are not switched on for this business.");
        }
        if (member.walkIn()) {
            throw new ConflictException("The walk-in customer cannot hold points.");
        }
        int points = req.points();
        if (points == 0 || Math.abs((long) points) > 1_000_000) {
            throw new IllegalArgumentException("Enter how many points to add or take away.");
        }
        BigDecimal value = s.pointValue().multiply(BigDecimal.valueOf(Math.abs(points)));
        Long branchId = RequestContext.get().branchId();
        String journal = ledger.journal(companyId, branchId, "Customer points adjusted",
                points > 0 ? GlConfigKey.LOYALTY_EXPENSE : GlConfigKey.POINTS_PAYABLE,
                points > 0 ? GlConfigKey.POINTS_PAYABLE : GlConfigKey.LOYALTY_EXPENSE, value);
        if (!store.movePoints(companyId, member.id(), points, false)) {
            throw new ConflictException("The customer does not have that many points.");
        }
        String entry = store.addPointEntry(companyId, branchId, member.id(), "ADJUSTED", points,
                value, ledger.baseCurrency(companyId), null, null, req.reason().trim(), journal,
                RequestContext.get().userId());
        audit.record(AuditEvent.of(AuditActions.CUSTOMER_POINTS_ADJUST, "customers", member.id(),
                        member.uid())
                .detail(Map.of("points", points, "reason", req.reason().trim(), "entryUid", entry)));
        return pointsOf(member(customerUid));
    }

    @Override
    public void expire(Long companyId) {
        RewardsStore.Settings s = store.settings(companyId);
        Long branchId = RequestContext.get() == null ? null : RequestContext.get().branchId();
        for (RewardsStore.Voucher due
                : store.expiredButOpen(companyId, calendar.today(companyId))) {
            RewardsStore.Voucher v = store.lockVoucher(companyId, due.id()).orElseThrow();
            if ("ACTIVE".equals(v.status()) && v.expiresOn().isBefore(calendar.today(companyId))) {
                ledger.forfeit(v, "EXPIRED", "EXPIRED", null);
            }
        }
        // Points lapse only while the scheme runs: switched off, nothing is taken away.
        if (s.pointsEnabled()) {
            Timestamp cutOff = Timestamp.from(calendar.now(companyId)
                    .minusMonths(s.pointsExpiryMonths()).toInstant());
            for (Long customerId : store.lapsedMembers(companyId, cutOff, null)) {
                ledger.lapse(companyId, branchId, customerId);
            }
        }
    }

    private CustomerPointsDto pointsOf(RewardsStore.Member m) {
        RewardsStore.Settings s = store.settings(m.companyId());
        return new CustomerPointsDto(m.uid(), m.points(), value(s, m.points()),
                store.latestPointEntries(m.companyId(), m.id()));
    }

    private static BigDecimal value(RewardsStore.Settings s, int points) {
        return s.pointValue().multiply(BigDecimal.valueOf(Math.max(points, 0)));
    }

    private RewardsStore.Member member(String customerUid) {
        RewardsStore.Member member = store.memberByUid(customerUid)
                .orElseThrow(() -> new NotFoundException("Customer not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), member.companyId());
        return member;
    }

    private Company company(String uid) {
        Company company = companies.findByUid(uid)
                .orElseThrow(() -> new NotFoundException("Company not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), company.getId());
        return company;
    }

    private static <T> T or(T value, T fallback) {
        return value == null ? fallback : value;
    }

    private static BigDecimal positive(BigDecimal value, String what) {
        if (value.signum() <= 0 || value.compareTo(new BigDecimal("1000000000")) > 0) {
            throw new IllegalArgumentException(what + " must be more than zero.");
        }
        return value;
    }

    private static int within(int value, int min, int max, String what) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(
                    what + " must be between " + min + " and " + max + ".");
        }
        return value;
    }

    private static RewardsSettingsDto dto(String companyUid, RewardsStore.Settings s) {
        return new RewardsSettingsDto(companyUid, s.pointsEnabled(), s.spendPerPoint(),
                s.pointValue(), s.minPointsToUse(), s.pointsExpiryMonths(), s.vouchersEnabled(),
                s.voucherExpiryMonths(), s.refundToVoucher());
    }
}
