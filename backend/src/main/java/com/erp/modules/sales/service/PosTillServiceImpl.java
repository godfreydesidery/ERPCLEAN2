package com.erp.modules.sales.service;

import com.erp.modules.cashbank.repository.CashBankAccountRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.service.UserLookupService;
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.UpdatePosTillRequest;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.PosTill;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.PosTillRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PosTillServiceImpl implements PosTillService {

    /**
     * Stands in for an occupant the IAM lookup can no longer name (account removed). Says the same
     * thing the till app used to say on its own — friendly, and never an id.
     */
    private static final String UNNAMED_CASHIER = "Another cashier";

    private final PosTillRepository          tills;
    private final CompanyRepository          companies;
    private final CashBankAccountRepository  cashAccounts;
    private final PosSessionRepository       sessions;
    private final UserLookupService          userLookup;
    private final ScopeGuard                 scopeGuard;
    private final AuditService               audit;
    private final SalesDepthNumberGenerator  numberGen;
    /** ADR-0069 D-5: plan caps. */
    private final com.erp.modules.subscription.service.SubscriptionGate subscriptionGate;

    public PosTillServiceImpl(PosTillRepository tills,
                               CompanyRepository companies,
                               CashBankAccountRepository cashAccounts,
                               PosSessionRepository sessions,
                               UserLookupService userLookup,
                               ScopeGuard scopeGuard,
                               AuditService audit,
                               SalesDepthNumberGenerator numberGen,
                               com.erp.modules.subscription.service.SubscriptionGate subscriptionGate) {
        this.subscriptionGate = subscriptionGate;
        this.tills        = tills;
        this.companies    = companies;
        this.cashAccounts = cashAccounts;
        this.sessions     = sessions;
        this.userLookup   = userLookup;
        this.scopeGuard   = scopeGuard;
        this.audit        = audit;
        this.numberGen    = numberGen;
    }

    /** ADR-0084 A-1: the till's safe. Setter-injected so the hand-built unit tests are unchanged. */
    private TillCashStore tillCash;

    @org.springframework.beans.factory.annotation.Autowired
    void setTillCash(TillCashStore tillCash) {
        this.tillCash = tillCash;
    }

    @Override
    public PosTillDto createTill(CreatePosTillRequest req) {
        var company = companies.findByUid(req.companyUid())
                .orElseThrow(() -> NotFoundException.of("Company", req.companyUid()));
        scopeGuard.assertCanActIn(RequestContext.get(), company.getId());
        subscriptionGate.assertCanAddInCompany(company.getId(),
                com.erp.modules.subscription.domain.enums.CapResource.TILLS);

        Long cashAccountId = resolveCashAccount(company.getId(), req.cashBankAccountUid());

        var till = new PosTill(company.getId(), req.branchId(), req.name(),
                cashAccountId, actorId());
        // Generate a short per-company code (was left null forever — busy-day-sim bugfix; the
        // open-shift card needs something more legible than a blank field).
        till.setCode(numberGen.nextPosTill(company.getId()));
        if (tillCash != null) {
            till.setSafeAccountId(tillCash.requireSafeId(company.getId(), req.safeAccountUid()));
        }
        till = tills.save(till);

        audit.record(AuditEvent.of(AuditActions.POS_TILL_CREATE, "pos_tills", till.getId(), till.getUid())
                .detail(Map.of("name", till.getName())));
        return toDto(till);
    }

    @Override
    @Transactional(readOnly = true)
    public PosTillDto getTillByUid(String uid) {
        var till = requireTill(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), till.getCompanyId());
        return toDto(till);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PosTillDto> listTillsByBranch(Long companyId, Long branchId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        var rows = tills.findByCompanyIdAndBranchId(companyId, branchId);
        // Occupancy first, then ONE name lookup for every occupant on the branch. Mapping row by
        // row would ask IAM for a name per till — an N+1 that grows with the branch's till count.
        var openByTillId = rows.stream().collect(Collectors.toMap(
                PosTill::getId,
                t -> sessions.findByPosTillIdAndStatus(t.getId(), PosSessionStatus.OPEN)));
        var names = cashierNames(openByTillId.values());
        var safes = safeLabels(companyId);
        return rows.stream().map(t -> toDto(t, openByTillId.get(t.getId()), names, safes)).toList();
    }

    @Override
    public void deactivateTill(String uid) {
        var till = requireTill(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), till.getCompanyId());
        till.setStatus(MasterStatus.INACTIVE);
        till.setRestaurantOfflineMain(false);
        till.setUpdatedAt(Instant.now());
        till.setUpdatedBy(actorId());
        audit.record(AuditEvent.of(AuditActions.POS_TILL_DEACTIVATE, "pos_tills", till.getId(), till.getUid()));
    }

    @Override
    public PosTillDto reactivateTill(String uid) {
        var till = requireTill(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), till.getCompanyId());
        if (till.getStatus() == MasterStatus.ACTIVE) {
            throw new IllegalArgumentException("This till is already active.");
        }
        if (till.getStatus() != MasterStatus.INACTIVE) {
            throw new IllegalArgumentException("Only a deactivated till can be activated again.");
        }
        // Re-activating takes a till slot, exactly like adding one (ADR-0069 D-5).
        subscriptionGate.assertCanAddInCompany(till.getCompanyId(),
                com.erp.modules.subscription.domain.enums.CapResource.TILLS);
        till.setStatus(MasterStatus.ACTIVE);
        till.setRestaurantOfflineMain(false);
        till.setUpdatedAt(Instant.now());
        till.setUpdatedBy(actorId());
        audit.record(AuditEvent.of(AuditActions.POS_TILL_REACTIVATE, "pos_tills", till.getId(), till.getUid()));
        return toDto(till);
    }

    @Override
    public PosTillDto setOfflineAllowed(String uid, boolean offlineAllowed) {
        var till = requireTill(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), till.getCompanyId());
        if (till.isOfflineAllowed() != offlineAllowed) {
            till.setOfflineAllowed(offlineAllowed);
            // A till that may not work offline cannot stay the restaurant's offline main till.
            if (!offlineAllowed) {
                till.setRestaurantOfflineMain(false);
            }
            till.setUpdatedAt(Instant.now());
            till.setUpdatedBy(actorId());
            audit.record(AuditEvent.of(AuditActions.POS_TILL_UPDATE, "pos_tills", till.getId(), till.getUid())
                    .detail(java.util.Map.of("offlineAllowed", String.valueOf(offlineAllowed))));
        }
        return toDto(till);
    }

    @Override
    public PosTillDto setRestaurantOfflineMain(String uid, boolean main) {
        var till = requireTill(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), till.getCompanyId());
        if (main) {
            if (till.isMobile()) {
                throw new IllegalArgumentException("A phone till cannot be the main till.");
            }
            if (till.getStatus() != MasterStatus.ACTIVE) {
                throw new IllegalArgumentException("Activate this till first.");
            }
            if (!till.isOfflineAllowed()) {
                throw new IllegalArgumentException(
                        "Allow this till to sell without internet first.");
            }
        }
        if (till.isRestaurantOfflineMain() == main) {
            return toDto(till);
        }
        if (main) {
            for (PosTill other : tills.findByCompanyIdAndBranchIdAndRestaurantOfflineMainTrue(
                    till.getCompanyId(), till.getBranchId())) {
                markMain(other, false);
                // Written first: the branch may only ever have one main till.
                tills.saveAndFlush(other);
            }
        }
        markMain(till, main);
        return toDto(till);
    }

    private void markMain(PosTill till, boolean main) {
        till.setRestaurantOfflineMain(main);
        till.setUpdatedAt(Instant.now());
        till.setUpdatedBy(actorId());
        audit.record(AuditEvent.of(AuditActions.POS_TILL_UPDATE, "pos_tills", till.getId(), till.getUid())
                .detail(Map.of("restaurantOfflineMain", String.valueOf(main))));
    }

    @Override
    public PosTillDto updateTill(String uid, UpdatePosTillRequest req) {
        var till = requireTill(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), till.getCompanyId());
        if (req.name() != null && !req.name().isBlank()) {
            till.setName(req.name().trim());
        }
        Long before = till.getSafeAccountId();
        till.setSafeAccountId(tillCash.requireSafeId(till.getCompanyId(), req.safeAccountUid()));
        till.setUpdatedAt(Instant.now());
        till.setUpdatedBy(actorId());
        audit.record(AuditEvent.of(AuditActions.POS_TILL_UPDATE, "pos_tills", till.getId(), till.getUid())
                .detail(Map.of("name", till.getName(),
                        "safeAccountId", String.valueOf(till.getSafeAccountId()),
                        "previousSafeAccountId", String.valueOf(before))));
        tills.saveAndFlush(till);
        return toDto(till);
    }

    private PosTill requireTill(String uid) {
        return tills.findByUid(uid).orElseThrow(() -> NotFoundException.of("PosTill", uid));
    }

    private Long actorId() {
        var p = RequestContext.get();
        return (p != null) ? p.userId() : null;
    }

    /**
     * Resolves the cash/bank account id for a new till.
     * If {@code uid} is provided, fetch by (companyId, uid).
     * Otherwise fall back to the company's default active cash account.
     * Throws {@link ConflictException} if no usable account exists.
     */
    private Long resolveCashAccount(Long companyId, String uid) {
        if (uid != null && !uid.isBlank()) {
            return cashAccounts.findByCompanyIdAndUid(companyId, uid)
                    .orElseThrow(() -> NotFoundException.of("CashBankAccount", uid))
                    .getId();
        }
        // Default: company's default cash account
        return cashAccounts.findByCompanyIdAndIsDefaultTrue(companyId)
                .or(() -> cashAccounts.findByCompanyIdAndActive(companyId, true)
                        .stream().findFirst())
                .orElseThrow(() -> new ConflictException(
                        "No cash/bank account is configured for this company. Please create a cash account before setting up a POS till."))
                .getId();
    }

    /**
     * Maps a single till, naming its occupant when one exists. The open session is loaded once and
     * reused for every field (no extra query beyond the occupancy check that was always here).
     */
    private PosTillDto toDto(PosTill t) {
        var open = sessions.findByPosTillIdAndStatus(t.getId(), PosSessionStatus.OPEN);
        return toDto(t, open, cashierNames(List.of(open)),
                t.getSafeAccountId() == null ? Map.of() : safeLabels(t.getCompanyId()));
    }

    private Map<Long, TillCashStore.SafeLabel> safeLabels(Long companyId) {
        return tillCash == null ? Map.of() : tillCash.safeLabels(companyId);
    }

    /**
     * Maps a till against an already-loaded open session and an already-resolved name map, so a
     * list mapping resolves every occupant in one go (see {@link #listTillsByBranch}).
     *
     * <p>The occupant is exposed by id AND by name: the id answers "is this shift mine?", the name
     * answers "then whose is it?" — without it an occupied till only ever reads "another cashier".
     * A cashier IAM can no longer name falls back to that same neutral phrase; an internal id is
     * never surfaced as a label.
     */
    private PosTillDto toDto(PosTill t, Optional<PosSession> open, Map<Long, String> cashierNames,
                             Map<Long, TillCashStore.SafeLabel> safes) {
        var safe = t.getSafeAccountId() == null ? null : safes.get(t.getSafeAccountId());
        Long cashierId = open.map(PosSession::getCashierId).orElse(null);
        return new PosTillDto(t.getId(), t.getUid(), t.getCompanyId(), t.getBranchId(),
                t.getCode(), t.getName(), t.getCashBankAccountId(), t.getStatus(),
                open.isPresent(),
                open.map(PosSession::getUid).orElse(null),
                cashierId,
                cashierId == null ? null : cashierNames.getOrDefault(cashierId, UNNAMED_CASHIER),
                open.map(PosSession::getOpenedAt).orElse(null),
                t.isOfflineAllowed(),
                t.getMobileUserId(),
                safe == null ? null : safe.uid(),
                safe == null ? null : safe.name(),
                t.isRestaurantOfflineMain());
    }

    /** One IAM lookup for the cashiers holding the given sessions; empty when none are held. */
    private Map<Long, String> cashierNames(Collection<Optional<PosSession>> open) {
        var cashierIds = open.stream()
                .flatMap(Optional::stream)
                .map(PosSession::getCashierId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return userLookup.displayNamesByIds(cashierIds);
    }
}
