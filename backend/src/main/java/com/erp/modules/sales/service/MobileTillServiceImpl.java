package com.erp.modules.sales.service;

import com.erp.modules.cashbank.domain.entity.CashBankAccount;
import com.erp.modules.cashbank.repository.CashBankAccountRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.service.UserLookupService;
import com.erp.modules.parties.domain.entity.Customer;
import com.erp.modules.parties.domain.enums.AgentKind;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.repository.AgentRepository;
import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.sales.domain.dto.MobileTillStatusDto;
import com.erp.modules.sales.domain.dto.OpenMobileTillSessionRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.PosTill;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.PosTillRepository;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.modules.subscription.domain.enums.AddOn;
import com.erp.modules.subscription.domain.enums.CapResource;
import com.erp.modules.subscription.service.SubscriptionGate;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The caller's own phone till (ADR-0074 D-3..D-5).
 *
 * <p>Everything is resolved from the caller's verified {@link RequestContext} — their user, active
 * company and active branch (the branch header is checked against their assignments by the request
 * filter). Nothing is taken from a request parameter, so there is no id here to point at another
 * tenant's till.
 *
 * <p>This service creates tills and opens shifts; it never creates sales agents. A user without an
 * agent gets one from {@link InternalAgentProvisioner} on their first sale, exactly as at a counter
 * till; {@code NO_AGENT} is reported only where that provisioner would refuse.
 */
@Service
public class MobileTillServiceImpl implements MobileTillService {

    static final String SALE_PERMISSION = "POS.SALE.CREATE";
    static final String OPEN_PERMISSION = "POS.SESSION.OPEN";

    /** One "can't sell" reason, with the sentence the app shows (ADR-0074 D-5). */
    enum Reason {
        READ_ONLY("The system is read-only until the subscription is paid."),
        NOT_IN_PLAN(MobileTillGuard.Refusal.NOT_IN_PLAN.message()),
        NO_PERMISSION("You are not allowed to sell. Ask your manager."),
        NO_AGENT("Your sales agent record is not active. Ask your manager to reactivate it."),
        TILL_INACTIVE("Your phone till has been switched off. Ask your manager."),
        TILL_LIMIT("Your plan's till limit is reached, so a phone till cannot be added. "
                + "Ask your provider."),
        NO_CASH_ACCOUNT("The company has no cash account for a till. Ask your manager."),
        SHIFT_TOO_OLD("Your till shift from an earlier day is still open. Close it first, "
                + "then start selling.");

        private final String message;

        Reason(String message) {
            this.message = message;
        }
    }

    /** What {@link #evaluate} found: the refusal (null = can sell) and the rows it loaded. */
    private record State(Reason reason, String message, PosTill till, PosSession openSession) {
    }

    private final PosTillRepository tills;
    private final PosSessionRepository sessions;
    private final SalesInvoiceRepository invoices;
    private final PosSessionService sessionService;
    private final PosSessionAgePolicy sessionAgePolicy;
    private final CashBankAccountRepository cashAccounts;
    private final CompanyRepository companies;
    private final CustomerRepository customers;
    private final AgentRepository agents;
    private final UserLookupService userLookup;
    private final PermissionResolver permissionResolver;
    private final SubscriptionGate subscriptionGate;
    private final SalesDepthNumberGenerator numberGen;
    private final AuditService audit;

    public MobileTillServiceImpl(PosTillRepository tills,
                                 PosSessionRepository sessions,
                                 SalesInvoiceRepository invoices,
                                 PosSessionService sessionService,
                                 PosSessionAgePolicy sessionAgePolicy,
                                 CashBankAccountRepository cashAccounts,
                                 CompanyRepository companies,
                                 CustomerRepository customers,
                                 AgentRepository agents,
                                 UserLookupService userLookup,
                                 PermissionResolver permissionResolver,
                                 SubscriptionGate subscriptionGate,
                                 SalesDepthNumberGenerator numberGen,
                                 AuditService audit) {
        this.tills = tills;
        this.sessions = sessions;
        this.invoices = invoices;
        this.sessionService = sessionService;
        this.sessionAgePolicy = sessionAgePolicy;
        this.cashAccounts = cashAccounts;
        this.companies = companies;
        this.customers = customers;
        this.agents = agents;
        this.userLookup = userLookup;
        this.permissionResolver = permissionResolver;
        this.subscriptionGate = subscriptionGate;
        this.numberGen = numberGen;
        this.audit = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public MobileTillStatusDto status() {
        RequestContext.Principal caller = requireCaller();
        return toDto(caller, evaluate(caller));
    }

    @Override
    @Transactional
    public MobileTillStatusDto openSession(OpenMobileTillSessionRequest request) {
        RequestContext.Principal caller = requireCaller();
        State state = evaluate(caller);
        if (state.reason() == Reason.NO_PERMISSION) {
            throw new ForbiddenException(state.message());
        }
        if (state.reason() != null) {
            throw new ConflictException(state.message());
        }
        if (state.openSession() != null) {
            return toDto(caller, state); // idempotent: the shift is already open
        }

        PosTill till = state.till() != null ? state.till() : createTill(caller);
        BigDecimal opening = request == null || request.openingFloatAmount() == null
                ? BigDecimal.ZERO : request.openingFloatAmount();
        sessionService.openSession(new OpenSessionRequest(till.getUid(), opening));
        return toDto(caller, evaluate(caller));
    }

    // -------------------------------------------------------------------------

    private State evaluate(RequestContext.Principal caller) {
        Long companyId = caller.companyId();
        Long branchId = caller.branchId();
        Long userId = caller.userId();
        PosTill till = tills.findByCompanyIdAndBranchIdAndMobileUserId(companyId, branchId, userId)
                .orElse(null);
        PosSession open = till == null ? null
                : sessions.findByPosTillIdAndStatus(till.getId(), PosSessionStatus.OPEN).orElse(null);

        // The platform operator is never gated by a plan (ADR-0069 D-4); everyone else is.
        if (!caller.root()) {
            if (subscriptionGate.stageOfCompany(companyId).blocksWrites()) {
                return refuse(Reason.READ_ONLY, till, open);
            }
            if (!subscriptionGate.hasAddOnInCompany(companyId, AddOn.MOBILE_POS)) {
                return refuse(Reason.NOT_IN_PLAN, till, open);
            }
        }
        long now = System.currentTimeMillis();
        if (!permissionResolver.hasPermission(caller, SALE_PERMISSION, now)
                || !permissionResolver.hasPermission(caller, OPEN_PERMISSION, now)) {
            return refuse(Reason.NO_PERMISSION, till, open);
        }
        Reason agent = agentRefusal(companyId, userId);
        if (agent != null) {
            State refused = refuse(agent, till, open);
            // Root is a system account, never a salesperson (InternalAgentProvisioner).
            return caller.root()
                    ? new State(agent, "This account cannot sell. Sign in as a shop user.", till, open)
                    : refused;
        }

        if (till != null) {
            if (till.getStatus() != MasterStatus.ACTIVE) {
                return refuse(Reason.TILL_INACTIVE, till, open);
            }
            if (open != null && isTooOld(open)) {
                return refuse(Reason.SHIFT_TOO_OLD, till, open);
            }
            return new State(null, null, till, open);
        }
        // No phone till yet: report now what would stop the first sale from creating one.
        if (resolveCashAccount(companyId).isEmpty()) {
            return refuse(Reason.NO_CASH_ACCOUNT, null, null);
        }
        if (!subscriptionGate.canAddInCompany(companyId, CapResource.TILLS)) {
            return refuse(Reason.TILL_LIMIT, null, null);
        }
        return new State(null, null, null, null);
    }

    /**
     * {@code NO_AGENT} exactly where {@link InternalAgentProvisioner} would refuse a sale: the user's
     * internal agent was archived, or the user is not an active member of this company. A user who
     * simply never had one is fine — the first sale creates it.
     */
    private Reason agentRefusal(Long companyId, Long userId) {
        if (agents.findInternalAgentIdByCompanyAndUser(companyId, userId).isPresent()) {
            return null;
        }
        if (agents.existsByCompanyIdAndAppUserIdAndAgentKindAndStatusNot(
                companyId, userId, AgentKind.INTERNAL, MasterStatus.ACTIVE)) {
            return Reason.NO_AGENT;
        }
        return userLookup.isActiveUserInCompany(userId, companyId) ? null : Reason.NO_AGENT;
    }

    private boolean isTooOld(PosSession open) {
        Duration max = sessionAgePolicy.maxOpenAge(open.getCompanyId());
        if (max == null || max.isZero() || max.isNegative() || open.getOpenedAt() == null) {
            return false; // zero = no limit (V113)
        }
        return open.getOpenedAt().isBefore(Instant.now().minus(max));
    }

    private PosTill createTill(RequestContext.Principal caller) {
        Long companyId = caller.companyId();
        subscriptionGate.assertCanAddInCompany(companyId, CapResource.TILLS);
        CashBankAccount account = resolveCashAccount(companyId)
                .orElseThrow(() -> new ConflictException(Reason.NO_CASH_ACCOUNT.message));
        String person = userLookup.displayNamesByIds(Set.of(caller.userId()))
                .getOrDefault(caller.userId(), caller.username());
        PosTill till = PosTill.mobile(companyId, caller.branchId(), tillName(person),
                account.getId(), caller.userId());
        till.setCode(numberGen.nextPosTill(companyId));
        try {
            till = tills.saveAndFlush(till);
        } catch (DataIntegrityViolationException concurrentFirstSale) {
            // ux_pos_tills_mobile_user_branch: the same user's other request created it first.
            throw new ConflictException("Your phone till is being set up. Please try again.");
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("name", till.getName());
        detail.put("mobileUserId", caller.userId());
        audit.record(AuditEvent.of(AuditActions.POS_TILL_CREATE, "pos_tills", till.getId(),
                till.getUid()).detail(detail));
        return till;
    }

    /** "Mobile — {name}", cut to the column's 60 characters. */
    static String tillName(String person) {
        String name = "Mobile — " + (person == null || person.isBlank() ? "user" : person.strip());
        return name.length() <= 60 ? name : name.substring(0, 60);
    }

    /** Same resolution as a counter till and the tenant provisioner: the default, else any active. */
    private Optional<CashBankAccount> resolveCashAccount(Long companyId) {
        return cashAccounts.findByCompanyIdAndIsDefaultTrue(companyId)
                .or(() -> cashAccounts.findByCompanyIdAndActive(companyId, true).stream()
                        .findFirst());
    }

    private MobileTillStatusDto toDto(RequestContext.Principal caller, State s) {
        Long companyId = caller.companyId();
        String currency = companies.findScopedById(companyId).map(c -> c.getBaseCurrency())
                .orElse(null);
        Customer walkIn = walkInCustomer(companyId);
        PosTill till = s.till();
        PosSession open = s.openSession();
        int count = open == null ? 0 : Math.toIntExact(invoices.countByPosSession(open.getId()));
        // Whoever may not settle a till counts it blind, so the running total is withheld too.
        boolean blind = open != null && !permissionResolver.hasPermission(caller,
                PosSessionServiceImpl.PAYOUT_APPROVAL_PERMISSION, System.currentTimeMillis());
        BigDecimal total = blind ? null : open == null ? BigDecimal.ZERO
                : Optional.ofNullable(invoices.sumGrossByPosSession(open.getId()))
                        .orElse(BigDecimal.ZERO);
        return new MobileTillStatusDto(
                s.reason() == null,
                s.reason() == null ? null : s.reason().name(),
                s.message(),
                companyId,
                caller.branchId(),
                currency,
                walkIn == null ? null : walkIn.getId(),
                walkIn == null ? null : walkIn.getUid(),
                walkIn == null ? null : walkIn.getDisplayName(),
                till == null ? null : till.getUid(),
                till == null ? null : till.getName(),
                open == null ? null : open.getUid(),
                open == null ? null : open.getSessionNumber(),
                open == null ? null : open.getOpenedAt(),
                count,
                total);
    }

    /** The company's first ACTIVE walk-in customer (the one the tenant was provisioned with). */
    private Customer walkInCustomer(Long companyId) {
        return customers.searchByKind(companyId, CustomerKind.CASH_WALK_IN, null,
                        PageRequest.of(0, 20, Sort.by("id"))).stream()
                .filter(c -> c.getStatus() == MasterStatus.ACTIVE)
                .findFirst().orElse(null);
    }

    private static State refuse(Reason reason, PosTill till, PosSession open) {
        return new State(reason, reason.message, till, open);
    }

    private static RequestContext.Principal requireCaller() {
        RequestContext.Principal caller = RequestContext.get();
        if (caller == null || caller.userId() == null) {
            throw new ForbiddenException("Sign in to sell.");
        }
        if (caller.companyId() == null || caller.branchId() == null) {
            throw new ConflictException("Choose a branch before selling.");
        }
        return caller;
    }
}
