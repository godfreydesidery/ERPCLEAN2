package com.erp.modules.iam.service;

import com.erp.modules.iam.domain.dto.CreateUserRequest;
import com.erp.modules.iam.domain.dto.SetPasswordRequest;
import com.erp.modules.iam.domain.dto.UpdateUserRequest;
import com.erp.modules.iam.domain.dto.UserDto;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.domain.entity.UserCompany;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.iam.repository.UserCompanyRepository;
import com.erp.modules.iam.repository.UserRoleRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;

import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.repository.Lookups;
import com.erp.platform.security.AuthorityCeiling;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.password.PasswordPolicy;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * User administration (DATA-MODEL §1.4). Usernames are stored lowercased and are org-unique;
 * passwords go through {@link PasswordPolicy} + bcrypt. {@code is_root} is never set here — only
 * {@code BootstrapRunner} mints the root admin — so a created/updated user can never gain super-admin
 * via the API. Disabling a root user is refused (it could lock the deployment out of administration).
 *
 * <p><b>Tenant-isolation (security audit 2026-06-26).</b> All five mutators (update, disable,
 * enable, unlock, setPassword) now gate on the same company-membership check as {@link #getByUid}:
 * a non-root principal may only mutate users who are members of the principal's active company.
 * Out-of-scope and root-user targets both yield {@code 404} to avoid existence leakage.
 */
@Service
@Transactional
public class UserServiceImpl implements UserService {

    /**
     * The sentinel platform organisation's alias (ADR-0062 D-2). Users created inside it keep BARE
     * usernames — see {@code composeUsername}.
     *
     * <p>The organisation itself does not exist yet (D-2 stage 2), so this is currently unreachable.
     * It is here rather than added later because the day that organisation is created is the day the
     * rule has to already hold: a platform operator issued as {@code ops@platform} would have to be
     * renamed afterwards, and usernames are never rewritten (§0.2).
     */
    private static final String PLATFORM_ORGANISATION_ALIAS = "platform";

    private final AppUserRepository users;
    private final UserCompanyRepository userCompanies;
    private final UserRoleRepository userRoles;
    private final CompanyRepository companies;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final AuditService audit;
    private final AuthorityCeiling authorityCeiling;
    private final OrganisationRepository organisations;
    /** ADR-0069 D-5: plan caps. */
    private final com.erp.modules.subscription.service.SubscriptionGate subscriptionGate;

    public UserServiceImpl(AppUserRepository users,
                           UserCompanyRepository userCompanies,
                           UserRoleRepository userRoles,
                           CompanyRepository companies,
                           PasswordEncoder passwordEncoder,
                           PasswordPolicy passwordPolicy,
                           AuditService audit,
                           AuthorityCeiling authorityCeiling,
                           OrganisationRepository organisations,
                           com.erp.modules.subscription.service.SubscriptionGate subscriptionGate) {
        this.subscriptionGate = subscriptionGate;
        this.organisations = organisations;
        this.users = users;
        this.userCompanies = userCompanies;
        this.userRoles = userRoles;
        this.companies = companies;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.audit = audit;
        this.authorityCeiling = authorityCeiling;
    }

    @Override
    public UserDto create(CreateUserRequest request) {
        RequestContext.Principal creator = RequestContext.get();
        String username = composeUsername(request.username(), creator);
        if (users.existsByUsername(username)) {
            throw new ConflictException("Username already exists: " + username);
        }
        passwordPolicy.validate(request.password());
        // ADR-0075 D-4: a new user holds no roles, so takes no seat yet - the user cap is checked
        // when a role is granted (UserRoleServiceImpl), which is what makes a user count.

        AppUser user = new AppUser(
                username, passwordEncoder.encode(request.password()), request.displayName());
        user.setEmail(request.email());
        user.setPhone(request.phone());
        // ADM-02: the administrator chose this password, so it is temporary — the user must
        // replace it at first sign-in (enforced by the client from TokenResponse/MeResponse).
        user.setMustChangePassword(true);
        // is_root stays false by default — never settable via the API.

        // The new user belongs to the CREATOR's tenant (ADR-0062 P2-1). Taken from the
        // authenticated principal, never from the request body: accepting a tenant from input is
        // exactly the caller-supplied scope this design exists to remove, and it would let an
        // administrator mint an account inside somebody else's organisation.
        user.setOrganisationId(creator != null ? creator.organisationId() : null);
        AppUser saved = users.save(user);

        audit.record(AuditEvent.of(AuditActions.USER_CREATE, "app_users", saved.getId(), saved.getUid())
                .detail(Map.of("username", saved.getUsername(), "displayName", saved.getDisplayName())));

        // ADR-0046 create-time analogue: a non-root admin can only create users within their own
        // company scope, so the created user must immediately BE a member of the creator's active
        // company — otherwise it belongs to no company and is invisible in the creator's (company-
        // scoped) list(), while a re-create trips "Username already exists" (F-bug, user-reported).
        // Establishing the membership in THIS transaction keeps create atomic (fail-closed: if the
        // membership insert fails, the whole create rolls back). Root / no-company creators are left
        // unassigned exactly as before (root has no single company and sees everyone anyway).
        establishCreatorCompanyMembership(saved);

        return UserDto.from(saved);
    }

    /**
     * Grants the newly-created {@code user} an explicit {@link UserCompany} membership in the
     * creator's active company, in the same transaction as the user save.
     *
     * <p>No-op when the caller is root or has no active company context (ADR-0046: root has no
     * single company). Idempotent — skips if an active membership already exists (defensive; a
     * brand-new user never does). The audited grant mirrors {@link UserCompanyServiceImpl#assign}
     * so the membership shows up in the append-only trail like any explicit assignment.
     */
    private void establishCreatorCompanyMembership(AppUser user) {
        RequestContext.Principal principal = RequestContext.get();
        if (principal == null || principal.root()) {
            return; // root / no principal → leave unassigned (root sees all; no single company)
        }
        Long companyId = principal.companyId();
        if (companyId == null) {
            return; // no active company scope → nothing to assign
        }
        if (userCompanies.existsByUserIdAndCompanyIdAndRevokedAtIsNull(user.getId(), companyId)) {
            return; // already a member — idempotent, no duplicate row
        }
        // findScopedById (not findById): companyId is the caller's OWN JWT scope, not request
        // input — a self-scope lookup, exempt from the confused-deputy guard by name.
        Company company = companies.findScopedById(companyId).orElse(null);
        if (company == null) {
            return; // active company vanished (shouldn't happen) → fail-open on membership only
        }
        UserCompany membership = new UserCompany(user.getId(), company, principal.userId());
        UserCompany savedMembership = userCompanies.save(membership);

        audit.record(AuditEvent.of(AuditActions.USER_COMPANY_ASSIGN, "user_company",
                        savedMembership.getId(), savedMembership.getUid())
                .detail(Map.of("userUid", user.getUid(), "companyUid", company.getUid())));
    }

    @Override
    @Transactional(readOnly = true)
    public UserDto getByUid(String uid) {
        AppUser user = requireByUid(uid);
        RequestContext.Principal principal = RequestContext.get();
        // Root always resolves; non-root callers are subject to two guards:
        //   1. Root user → 404 (don't reveal existence — security hardening 2026-06-25).
        //   2. Out-of-company → 404 (tenant-isolation fix, security audit 2026-06-25).
        // P3-8: applies to root as well, and BEFORE the root branch below - resolving a user by uid
        // across a tenant boundary is the confused-deputy shape this whole phase exists to close.
        // NotFound, never Forbidden: "exists but is not yours" is an existence oracle.
        if (principal != null && principal.root()
                && principal.organisationId() != null
                && user.getOrganisationId() != null
                && !principal.organisationId().equals(user.getOrganisationId())) {
            throw NotFoundException.of("User", uid);
        }
        if (principal == null || !principal.root()) {
            if (user.isRoot()) {
                throw NotFoundException.of("User", uid);
            }
            Long companyId = (principal != null) ? principal.companyId() : null;
            if (companyId == null || !users.existsUserInCompany(user.getId(), companyId)) {
                throw NotFoundException.of("User", uid);
            }
        }
        return UserDto.from(user);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserDto> list() {
        // Root sees everyone org-wide (including other root users).
        // Non-root (and null principal → no company context) sees only non-root users in their
        // company; null company → fail-closed empty list.
        RequestContext.Principal principal = RequestContext.get();
        if (principal != null && principal.root()) {
            // P3-8 (ADR-0062): "org-wide" used to mean the whole DATABASE — on a shared instance one
            // is_root row would list every customer's staff, by name. Root now sees its own tenant.
            // NULL-tolerant: an unattributed account must stay visible to the screen an admin would
            // use to spot and fix it. A root with no organisation of its own falls back to the old
            // behaviour rather than seeing nothing — a data gap must not blank the admin console.
            Long org = principal.organisationId();
            return (org == null ? users.findAllByOrderByUsername()
                                : users.findVisibleToOrganisationOrderByUsername(org))
                    .stream().map(UserDto::from).toList();
        }
        Long companyId = (principal != null) ? principal.companyId() : null;
        if (companyId == null) {
            return List.of();
        }
        return users.findNonRootInCompanyOrderByUsername(companyId).stream()
                .map(UserDto::from).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserDto> listOrgWide() {
        // Root sees the full org list; non-root callers see org-wide but without root users.
        RequestContext.Principal principal = RequestContext.get();
        // P3-4 (ADR-0062): confined to the caller's tenant, ROOT INCLUDED. The root exemption here
        // was the whole hole: `is_root` is deployment-global, so an unscoped root list returns every
        // non-root user in the DATABASE - a complete cross-tenant directory, and under the @alias
        // convention the tenant list with it. D-2 re-bounds root to "full authority inside my own
        // organisation", and this is one of the places that has to mean something.
        Long org = principal == null ? null : principal.organisationId();
        if (org == null) {
            // No tenant context (bootstrap, async). Preserve the pre-tenancy behaviour rather than
            // returning an empty list to a legitimate caller mid-transition.
            return principal != null && principal.root()
                    ? users.findAllByOrderByUsername().stream().map(UserDto::from).toList()
                    : users.findByRootFalseOrderByUsername().stream().map(UserDto::from).toList();
        }
        return users.findByRootFalseAndOrganisationIdOrderByUsername(org).stream()
                .map(UserDto::from).toList();
    }

    @Override
    public UserDto updateByUid(String uid, UpdateUserRequest request) {
        AppUser user = requireInScope(uid);
        user.setDisplayName(request.displayName());
        user.setEmail(request.email());
        user.setPhone(request.phone());

        // D-6: fact-only — no old/new field values in the detail (minimise PII in the trail).
        audit.record(AuditEvent.of(AuditActions.USER_UPDATE, "app_users", user.getId(), user.getUid()));

        return UserDto.from(user); // dirty-checked within the TX
    }

    @Override
    public void disableByUid(String uid) {
        AppUser user = requireInScope(uid);
        if (user.isRoot()) {
            throw new ConflictException("A root administrator cannot be disabled via the API.");
        }
        MasterStatus previous = user.getStatus();
        user.setStatus(MasterStatus.INACTIVE);

        audit.record(AuditEvent.of(AuditActions.USER_DISABLE, "app_users", user.getId(), user.getUid())
                .detail(Map.of("previousStatus", previous.name(), "newStatus", MasterStatus.INACTIVE.name())));
    }

    @Override
    public void enableByUid(String uid) {
        AppUser user = requireInScope(uid);
        MasterStatus previous = user.getStatus();
        // Re-activating a user whose roles make them a seat takes one (ADR-0075 D-4); a waiter or a
        // user without roles does not.
        Long seatsBefore = previous != MasterStatus.ACTIVE && user.getOrganisationId() != null
                ? subscriptionGate.seatsBefore(user.getOrganisationId()) : null;
        user.setStatus(MasterStatus.ACTIVE);
        if (seatsBefore != null) {
            subscriptionGate.assertSeatsAfter(user.getOrganisationId(), seatsBefore);
        }

        audit.record(AuditEvent.of(AuditActions.USER_ENABLE, "app_users", user.getId(), user.getUid())
                .detail(Map.of("previousStatus", previous.name(), "newStatus", MasterStatus.ACTIVE.name())));
    }

    @Override
    public void unlockByUid(String uid) {
        AppUser user = requireInScope(uid);
        user.unlock();

        audit.record(AuditEvent.of(AuditActions.USER_UNLOCK, "app_users", user.getId(), user.getUid()));
    }

    @Override
    public void setPasswordByUid(String uid, SetPasswordRequest request) {
        AppUser user = requireInScope(uid);

        // ADR-0059 authority-containment: you may not reset the password of a user who OUTRANKS you.
        // Resolve the target's effective permissions across the caller's active company (branch-
        // agnostic — a takeover lands in the victim's default branch) and require them to be a subset
        // of the caller's. Closes the same-company peer/admin account-takeover path. Root is exempt;
        // requireInScope already 404s a root target for a non-root caller. Applied to setPassword ONLY
        // — update/disable/enable/unlock confer no authority.
        RequestContext.Principal principal = RequestContext.get();
        if (principal != null && !principal.root()) {
            Long companyId = principal.companyId();
            List<String> targetCodes = (companyId == null)
                    ? List.of()
                    : userRoles.resolvePermissionCodesAnyBranch(user.getId(), companyId);
            authorityCeiling.assertCanConfer(principal, targetCodes);
        }

        passwordPolicy.validate(request.password());
        user.changePassword(passwordEncoder.encode(request.password()), Instant.now());
        // ADM-02: an administrator-set password is temporary; the user must change it at sign-in.
        user.setMustChangePassword(true);

        // D-6: NEVER log the password or its hash — empty detail.
        audit.record(AuditEvent.of(AuditActions.USER_PASSWORD_SET, "app_users", user.getId(), user.getUid()));
    }

    @Override
    public void setPosPinByUid(String uid, String pin) {
        AppUser user = requireInScope(uid);
        // A PIN signs in as this user, exactly like a password reset: the same ceiling applies.
        RequestContext.Principal principal = RequestContext.get();
        if (principal != null && !principal.root()) {
            Long companyId = principal.companyId();
            List<String> targetCodes = (companyId == null)
                    ? List.of()
                    : userRoles.resolvePermissionCodesAnyBranch(user.getId(), companyId);
            authorityCeiling.assertCanConfer(principal, targetCodes);
        }
        PosPinPolicy.validate(pin);
        user.setPosPin(passwordEncoder.encode(pin), Instant.now());
        audit.record(AuditEvent.of(AuditActions.USER_POS_PIN_SET, "app_users", user.getId(), user.getUid()));
    }

    @Override
    public void clearPosPinByUid(String uid) {
        AppUser user = requireInScope(uid);
        user.clearPosPin();
        audit.record(AuditEvent.of(AuditActions.USER_POS_PIN_CLEAR, "app_users", user.getId(), user.getUid()));
    }

    private AppUser requireByUid(String uid) {
        return Lookups.orNotFound(users.findByUid(uid), "User", uid);
    }

    /**
     * Loads the user by uid and enforces tenant-isolation for non-root callers.
     *
     * <p>Mirrors the check in {@link #getByUid}: root users short-circuit to allowed; non-root
     * principals get {@code 404} (not {@code 403}) when the target is a root user OR the target
     * does not belong to the principal's active company — avoiding existence leakage identical to
     * the read path (security audit 2026-06-26).
     *
     * <p>This is intentionally 404, not 403, so a cross-tenant attacker cannot distinguish
     * "user exists in another company" from "user does not exist at all".
     */
    private AppUser requireInScope(String uid) {
        AppUser user = requireByUid(uid);
        RequestContext.Principal principal = RequestContext.get();

        // P3-3 (ADR-0062, G1/G12): the ORGANISATION check comes FIRST, before the company-membership
        // oracle below. That ordering is the whole point: the membership row is precisely what the
        // G1 takeover chain creates, so consulting it first means the attacker is asked to vouch for
        // themselves. Organisation membership cannot be granted by the caller.
        if (principal != null && principal.organisationId() != null
                && user.getOrganisationId() != null
                && !principal.organisationId().equals(user.getOrganisationId())) {
            throw NotFoundException.of("User", uid);
        }
        if (principal == null || !principal.root()) {
            if (user.isRoot()) {
                throw NotFoundException.of("User", uid);
            }
            Long companyId = (principal != null) ? principal.companyId() : null;
            if (companyId == null || !users.existsUserInCompany(user.getId(), companyId)) {
                throw NotFoundException.of("User", uid);
            }
        }
        return user;
    }

    /**
     * Builds the stored username from the LOCAL PART the caller supplied (ADR-0062 P2-2c).
     *
     * <p>The tenant half is never taken from input. It is resolved from the creator's own
     * {@code organisation_id} and appended here, so an administrator cannot mint an account that
     * reads as another customer's — {@code smith@othertenant} is not a username a client can ask
     * for. That is why any {@code @} in the local part is rejected outright rather than trimmed:
     * left alone, {@code smith@evil} would compose to {@code smith@evil@jambobora}.
     *
     * <p>D-7, as the owner stated it: <b>at login the user types the WHOLE username; at registration
     * the administrator types only the local part and the system appends the rest.</b> The tenant
     * half is therefore never typed by anyone — it is resolved here from the creator's own
     * organisation.
     *
     * <p>An organisation with no alias keeps BARE usernames. Note that
     * {@code TenancyReconciler} assigns an alias to EVERY organisation on boot, so on a live
     * installation this composes from the moment 1.8.0 lands — it is not dormant. That is why the
     * creation form must show the suffix and the composed result before saving (P6-2b): an
     * administrator who types {@code john}, is shown nothing, and tells the new starter to sign in
     * as {@code john} has been set up to fail. Names already issued are never rewritten (§0.2), so
     * an estate that predates this keeps its bare names alongside newly composed ones.
     */
    private String composeUsername(String requested, RequestContext.Principal creator) {
        String local = requested == null ? "" : requested.trim().toLowerCase();
        if (local.indexOf('@') >= 0) {
            throw new IllegalArgumentException("The username must not contain '@'.");
        }
        if (creator == null || creator.organisationId() == null) {
            return local;   // no tenant context (bootstrap, tests) — behave exactly as before
        }
        String alias = organisations.findScopedById(creator.organisationId())
                .map(Organisation::getAlias)
                .filter(a -> a != null && !a.isBlank())
                .orElse(null);

        // PLATFORM users stay PLAIN (owner, 2026-08-15). The suffix exists to keep usernames unique
        // ACROSS TENANTS so every customer can use the names their staff actually prefer - two
        // organisations can each have a `godfrey`. A platform operator belongs to no customer, there
        // is a handful of them, and they are unique among themselves already, so the suffix would be
        // noise on the accounts that most often get typed under pressure.
        if (PLATFORM_ORGANISATION_ALIAS.equals(alias)) {
            return local;
        }

        return alias == null ? local : local + "@" + alias;
    }
}
