package com.erp.modules.iam.service;

import com.erp.modules.iam.domain.dto.OrganisationDto;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.security.RequestContext;
import com.erp.modules.iam.domain.dto.CreateTenantRequest;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.common.domain.MasterStatus;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OrganisationServiceImpl implements OrganisationService {

    private final OrganisationRepository organisations;
    private final com.erp.platform.bootstrap.TenantProvisioningService provisioning;
    private final com.erp.platform.audit.AuditService audit;
    private final com.erp.platform.fiscal.FiscalisationProperties fiscal;
    private final com.erp.modules.iam.repository.CompanyRepository companies;
    private final com.erp.modules.iam.repository.AppUserRepository users;
    private final com.erp.modules.iam.repository.BranchRepository branches;
    private final com.erp.modules.iam.repository.UserRoleRepository userRoles;
    private final com.erp.platform.security.PlatformOrganisationRegistry platformRegistry;
    private final com.erp.modules.subscription.service.SubscriptionService subscriptions;
    private final com.erp.modules.subscription.service.SubscriptionGate subscriptionGate;

    public OrganisationServiceImpl(OrganisationRepository organisations,
                                   com.erp.platform.bootstrap.TenantProvisioningService provisioning,
                                   com.erp.platform.audit.AuditService audit,
                                   com.erp.platform.fiscal.FiscalisationProperties fiscal,
                                   com.erp.modules.iam.repository.CompanyRepository companies,
                                   com.erp.modules.iam.repository.AppUserRepository users,
                                   com.erp.modules.iam.repository.BranchRepository branches,
                                   com.erp.modules.iam.repository.UserRoleRepository userRoles,
                                   com.erp.platform.security.PlatformOrganisationRegistry platformRegistry,
                                   com.erp.modules.subscription.service.SubscriptionService subscriptions,
                                   com.erp.modules.subscription.service.SubscriptionGate subscriptionGate) {
        this.subscriptions = subscriptions;
        this.subscriptionGate = subscriptionGate;
        this.organisations = organisations;
        this.provisioning = provisioning;
        this.audit = audit;
        this.fiscal = fiscal;
        this.companies = companies;
        this.users = users;
        this.branches = branches;
        this.userRoles = userRoles;
        this.platformRegistry = platformRegistry;
    }

    @Override
    public OrganisationDto current() {
        // P3-7 (G5): the CALLER'S organisation. findFirstByOrderByIdAsc returned organisation #1 to
        // everybody, and 146 Angular components bootstrap their company picker from this call - so
        // on a shared instance every tenant but the lowest-id one would get somebody else's.
        RequestContext.Principal principal = RequestContext.get();
        if (principal != null && principal.organisationId() != null) {
            return organisations.findScopedById(principal.organisationId())
                    .map(OrganisationDto::from)
                    .orElseThrow(() -> new NotFoundException("No organisation exists yet."));
        }
        return organisations.findFirstByOrderByIdAsc()
                .map(OrganisationDto::from)
                .orElseThrow(() -> new NotFoundException(
                        "No organisation exists yet. Bootstrap the deployment first."));
    }

    @Override
    @Transactional
    public OrganisationDto createTenant(CreateTenantRequest request) {
        // R-1 (MULTITENANCY-PLAN §14.1, D-8): THE SHARED SERVER DOES NOT FISCALISE. The fiscal
        // provider is ONE global setting for the whole JVM (erp.fiscal.provider), so a second tenant
        // on a fiscalising server would have its sales sent under the first tenant's device and TIN
        // - a receipt issued in somebody else's name. Per-tenant provider settings arrive with the
        // real TRA adapter; until then the two cannot coexist, and the refusal is here, at the only
        // place a tenant is born. The reverse direction (a provider switched on once two tenants
        // exist) is refused at issue time in FiscalReceiptServiceImpl.
        //
        // Checked against the CONFIGURED provider, not a tenant count: a single-customer install with
        // a provider never reaches this endpoint at all, so nothing there changes.
        // The alias `platform` belongs to the platform organisation (owner, 2026-11-07): a customer
        // whose name is "platform" or LOOKS LIKE it (Pllatform, P1atform, Plat-form) is REFUSED, so a customer can never be mistaken for the
        // platform - protected from deletion, excluded from sign-in alias resolution, exempt from
        // the platform write guard's purpose. Checked before anything is created.
        if (com.erp.platform.bootstrap.OrganisationAlias.resemblesPlatform(
                request.organisationName())) {
            throw new ConflictException("That name is too close to \"Platform\", which is reserved "
                    + "for the platform organisation. Choose a different name.");
        }
        if (!"none".equals(fiscal.effectiveProvider())) {
            throw new ConflictException("A new organisation cannot be created on this server while "
                    + "fiscal receipts are switched on. Switch fiscalisation off first.");
        }
        // P5-2 (ADR-0062). Delegates to the SAME service bootstrap uses, so there is one seeding path
        // and no second copy to drift. The two tenants are no longer IDENTICAL, and deliberately so:
        // an operator is present here, so this path can carry a tax identity, a price list, a
        // counter customer and a till, while bootstrap - which runs unattended on an empty database,
        // with nobody to ask - passes null for every one of them and creates none.
        var provisioned = provisioning.provision(
                new com.erp.platform.bootstrap.TenantProvisioningService.NewTenantRequest(
                        request.organisationName(),
                        blankToNull(request.timeZone(), "Africa/Dar_es_Salaam"),
                        request.companyCode(), request.companyName(),
                        // Tax identity: NO fallback. Blank means the operator did not know it, and
                        // the answer is to record nothing rather than a value invented here.
                        blankToNull(request.companyLegalName()),
                        blankToNull(request.companyTaxId()),
                        blankToNull(request.companyVrn()),
                        request.branchCode(), request.branchName(),
                        request.adminUsername(), request.adminPassword(),
                        blankToNull(request.adminDisplayName(), request.adminUsername()),
                        blankToNull(request.baseCurrency(), "TZS"),
                        blankToNull(request.defaultCurrency(), "TZS"),
                        request.enabledCurrencies() == null || request.enabledCurrencies().isEmpty()
                                ? List.of("TZS") : request.enabledCurrencies(),
                        // Price list, walk-in customer, till: also no fallback. Each blank one
                        // creates nothing, which is the whole point — a price list named "Standard"
                        // that nobody asked for is worse than none at all.
                        blankToNull(request.priceListCode()),
                        blankToNull(request.priceListName()),
                        // Not blankToNull'd and not defaulted: null here means "the operator did not
                        // state a VAT stance", which the provisioner answers by leaving the entity
                        // default alone rather than picking one.
                        request.priceListIncludesVat(),
                        blankToNull(request.walkInCustomerName()),
                        blankToNull(request.posTillName()),
                        true,   // API-provisioned tenant: the admin's name composes (D-7)
                        // ...and is NOT root. This is a CUSTOMER's administrator, not the vendor's
                        // platform operator. Root short-circuits PermissionResolver entirely, so a
                        // root tenant administrator holds ORG.CREATE and ORG.SUSPEND in effect
                        // whatever the seed says — including over other customers' organisations.
                        // Their authority is the ORG_ADMIN role, which carries every non-platform
                        // permission that exists.
                        false));

        // ADR-0069 D-7: the new tenant starts a 14-day trial on the plan the operator chose.
        if (request.planCode() != null) {
            subscriptions.startTrial(provisioned.organisationId(), request.planCode(),
                    Boolean.TRUE.equals(request.addOnRestaurant()),
                    Boolean.TRUE.equals(request.addOnOrbixHq()));
        }

        // High-severity by nature: this is the vendor creating a customer. The admin password is
        // never part of the event - only who was created, and under what name.
        audit.record(AuditEvent.of(AuditActions.ORG_CREATE, "organisations",
                        provisioned.organisationId(), null)
                .detail(java.util.Map.of(
                        "organisationName", provisioned.organisationName(),
                        "companyCode", provisioned.companyCode(),
                        "adminUsername", provisioned.adminUsername())));

        return organisations.findScopedById(provisioned.organisationId())
                .map(OrganisationDto::from)
                .orElseThrow(() -> new NotFoundException("Organisation was not created."));
    }

    @Override
    @Transactional
    public OrganisationDto setStatus(String uid, boolean active) {
        // P5-3. Suspension is enforced at LOGIN (AuthServiceImpl.assertTenantIsOpen), not per
        // request: an already-issued access token stays valid for its remaining minutes. That is
        // deliberate - suspension is a commercial action, not an incident response, and tearing a
        // cashier's session out mid-sale would be the wrong tool. Use user deactivation for
        // incidents.
        var org = organisations.findByUid(uid)
                .orElseThrow(() -> new NotFoundException("Organisation not found."));

        RequestContext.Principal caller = RequestContext.get();

        // The platform organisation is never suspended (owner, 2026-11-07), from wherever the
        // request comes - including from inside an entered tenant, where it is "another
        // organisation" to the check below. Suspending it would lock out platform staff and, with
        // them, the only place tenants are administered.
        if (!active && platformRegistry.isPlatform(org.getId())
                && isPlatformOperator(caller)) {
            throw new ConflictException("The platform organisation cannot be suspended.");
        }
        boolean ownOrganisation = caller != null && caller.organisationId() != null
                && caller.organisationId().equals(org.getId());

        // ANOTHER TENANT'S ORGANISATION IS ONLY THE PLATFORM OPERATOR'S TO TOUCH. Defence in depth
        // for the R-2 gate on the controller: without this, the ONLY thing standing between a
        // customer's administrator and suspending a different customer is that they do not hold
        // ORG.SUSPEND — and holding a code is not how root works. Root short-circuits
        // PermissionResolver before the code is compared, so for four years of tenants provisioned
        // with is_root the gate was decorative. That is precisely the failure this method must not
        // depend on staying fixed upstream.
        //
        // NOT FOUND, never FORBIDDEN. Telling a caller that an organisation exists but belongs to
        // somebody else is an existence oracle over a uid an outsider might plausibly hold; the
        // refusal is deliberately indistinguishable from a uid that names nothing.
        if (!ownOrganisation && !isPlatformOperator(caller)) {
            throw new NotFoundException("Organisation not found.");
        }

        // A CALLER MAY NOT SUSPEND THEIR OWN TENANT. Suspension is enforced at login, so suspending
        // the organisation you are signed in to locks you out - and `resume` requires being signed
        // in. On a single-organisation install that is a hard brick recoverable only by direct SQL
        // against the customer's database. The codebase already states this invariant elsewhere:
        // UserServiceImpl refuses to disable a root admin precisely so somebody can still get back
        // in. Root is NOT exempt here: root is exactly the account that can reach this endpoint.
        if (!active && ownOrganisation) {
            throw new ConflictException(
                    "You cannot suspend the organisation you are signed in to.");
        }

        org.setStatus(active ? MasterStatus.ACTIVE : MasterStatus.INACTIVE);
        organisations.save(org);

        // The DETECTIVE half, and the only part of this method that changes what a live deployment
        // records today. A suspend/resume row named the target and nothing else, so "one customer's
        // administrator suspended another customer" and "the vendor suspended a customer" were the
        // same audit entry. Both organisation ids are carried, modelled on the ROOT_BYPASS row
        // ScopeGuard.assertCanActIn already writes whenever root acts outside its own company.
        audit.record(AuditEvent.of(active ? AuditActions.ORG_RESUME : AuditActions.ORG_SUSPEND,
                        "organisations", org.getId(), org.getUid())
                .detail(java.util.Map.of(
                        "callerOrganisationId",
                        String.valueOf(caller == null ? null : caller.organisationId()),
                        "targetOrganisationId", String.valueOf(org.getId()),
                        "crossTenant", String.valueOf(!ownOrganisation))));

        return OrganisationDto.from(org);
    }

    @Override
    @Transactional
    public OrganisationDto setBrandColor(String uid, String brandColor) {
        // Owner ruling (2026-12-02): Orbix sets each client's colour; a tenant's own administrator
        // cannot. Same defence in depth as setStatus - the controller gate is a platform-module code,
        // and this restates it here, answering NOT FOUND so the refusal is no existence oracle.
        RequestContext.Principal caller = RequestContext.get();
        if (!isPlatformOperator(caller)) {
            throw new NotFoundException("Organisation not found.");
        }
        var org = organisations.findByUid(uid)
                .orElseThrow(() -> new NotFoundException("Organisation not found."));

        String colour = BrandColors.normalise(brandColor);
        String previous = org.getBrandColor();
        org.setBrandColor(colour);
        organisations.save(org);

        audit.record(AuditEvent.of(AuditActions.ORG_BRAND_COLOR,
                        "organisations", org.getId(), org.getUid())
                .detail(java.util.Map.of(
                        "from", String.valueOf(previous),
                        "to", String.valueOf(colour))));
        return OrganisationDto.from(org);
    }

    /**
     * Whether the caller acts for the VENDOR rather than for a tenant.
     *
     * <p>Today that is exactly {@code is_root}, and this method is honest about what that buys:
     * <b>it denies nobody who could otherwise get here.</b> Root is simultaneously the only identity
     * that reaches this service without holding {@code ORG.SUSPEND} (PermissionResolver's
     * short-circuit) and the identity this exempts. Any non-root caller who arrives must hold the
     * code by a real grant, which {@code ORG_ADMIN} cannot supply (the seed's CROSS JOIN excludes the
     * {@code platform} module) and which a tenant cannot confer on itself (AuthorityCeiling refuses
     * to confer a code the conferrer does not hold).
     *
     * <p>It is written anyway, as one named method, for two reasons that are not defence in depth:
     * it is the single seam a seeded {@code PLATFORM_OPERATOR} role check lands in when that role
     * exists (AuthorityCeiling already names it; nothing seeds it), and it is a pinned test. What
     * genuinely closes the hole is that a tenant's administrator is no longer created root
     * ({@code TenantProvisioningService}); this states the rule that fix relies on.
     */
    static boolean isPlatformOperator(RequestContext.Principal caller) {
        return caller != null && caller.root();
    }

    private static String blankToNull(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    /**
     * The no-fallback half of the pair above: an absent key, {@code ""} and {@code "   "} all become
     * null, and null means "create nothing".
     *
     * <p>It exists as its own method rather than as {@code blankToNull(value, null)} because the
     * two-argument helper is really blank-to-FALLBACK — it is what turns a blank time zone into
     * Africa/Dar_es_Salaam — so passing a literal null there reads at the call site like an
     * oversight rather than the decision it is.
     */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    @Override
    public List<com.erp.modules.iam.domain.dto.TenantSummaryDto> listTenants() {
        // Same rule as setStatus: the endpoint is gated on a platform-module code, and this states
        // it again in the service so the list cannot be reached by a code being granted by mistake.
        // NOT FOUND rather than FORBIDDEN, for the same existence-oracle reason.
        RequestContext.Principal caller = RequestContext.get();
        if (!isPlatformOperator(caller)) {
            throw new NotFoundException("Organisation not found.");
        }
        Long callerOrg = caller.organisationId();
        return organisations.findAll(Sort.by("name")).stream()
                .map(o -> new com.erp.modules.iam.domain.dto.TenantSummaryDto(
                        o.getUid(), o.getName(), o.getAlias(), o.getStatus().name(),
                        o.getCreatedAt(),
                        companies.countByOrganisationId(o.getId()),
                        users.countByOrganisationId(o.getId()),
                        o.getId().equals(callerOrg),
                        subscriptionGate.entitlementOf(o.getId())
                                .map(e -> e.plan().name()).orElse(null),
                        subscriptionGate.stageOf(o.getId()).name(),
                        o.getBrandColor()))
                .toList();
    }

    @Override
    public com.erp.modules.iam.domain.dto.TenantEntryDto entryPoint(String organisationUid) {
        if (!isPlatformOperator(RequestContext.get())) {
            throw new NotFoundException("Organisation not found.");
        }
        var org = organisations.findByUid(organisationUid)
                .orElseThrow(() -> new NotFoundException("Organisation not found."));
        if (platformRegistry.isPlatform(org.getId())) {
            throw new ConflictException("This is the platform organisation. Use \"Return to my "
                    + "organisation\" to go back to it.");
        }
        var orgCompanies = companies.findByOrganisationIdOrderByName(org.getId());
        if (orgCompanies.isEmpty()) {
            throw new NotFoundException("This organisation has no company yet.");
        }
        var branch = entryBranch(orgCompanies)
                .orElseThrow(() -> new NotFoundException(
                        "None of this organisation's companies has a branch yet."));
        return new com.erp.modules.iam.domain.dto.TenantEntryDto(org.getUid(), org.getName(),
                branch.getCompany().getName(), branch.getUid(), branch.getName(), branch.getCode());
    }

    /**
     * The branch the operator lands in, searched across ALL the tenant's companies (by name): a
     * usable default branch first, then any usable branch, then any branch at all. Looking only at
     * the first company by name refused a tenant whose newest company had no branch yet, while its
     * other company had several.
     */
    private java.util.Optional<com.erp.modules.iam.domain.entity.Branch> entryBranch(
            List<com.erp.modules.iam.domain.entity.Company> orgCompanies) {
        for (var c : orgCompanies) {
            var preferred = branches.findByCompanyIdAndIsDefaultTrue(c.getId())
                    .filter(com.erp.modules.iam.domain.entity.Branch::isUsableForSession);
            if (preferred.isPresent()) {
                return preferred;
            }
        }
        List<com.erp.modules.iam.domain.entity.Branch> all = orgCompanies.stream()
                .flatMap(c -> branches.findByCompanyIdOrderByName(c.getId()).stream())
                .toList();
        return all.stream().filter(com.erp.modules.iam.domain.entity.Branch::isUsableForSession)
                .findFirst()
                .or(() -> all.stream().findFirst());
    }

    @Override
    @Transactional
    public OrganisationDto createPlatformOrganisation(
            com.erp.modules.iam.domain.dto.CreatePlatformOrganisationRequest request) {
        RequestContext.Principal caller = RequestContext.get();
        if (!isPlatformOperator(caller)) {
            throw new NotFoundException("Organisation not found.");
        }
        if (organisations.findByAlias(
                com.erp.platform.security.PlatformOrganisationRegistry.PLATFORM_ALIAS).isPresent()) {
            throw new ConflictException("A platform organisation already exists.");
        }
        // Self-scope read: the caller's OWN row, by the id on its own principal.
        var operator = users.findScopedById(caller.userId())
                .orElseThrow(() -> new NotFoundException("Organisation not found."));
        // Must be done from HOME, not from inside an entered tenant: the move is about the
        // operator's own organisation, and that is the one named in the confirmation.
        if (!java.util.Objects.equals(operator.getOrganisationId(), caller.organisationId())) {
            throw new ConflictException("Return to your organisation first.");
        }
        var home = organisations.findScopedById(operator.getOrganisationId())
                .orElseThrow(() -> new NotFoundException("Organisation not found."));
        if (request == null || request.confirmName() == null
                || !home.getName().equals(request.confirmName())) {
            throw new IllegalArgumentException(
                    "The confirmation does not match the organisation's name. Type the name exactly.");
        }
        if (users.countByOrganisationIdAndRootTrue(home.getId()) > 1) {
            throw new ConflictException("Another root account still belongs to " + home.getName()
                    + ". Only one platform operator can be moved; contact support.");
        }
        if (userRoles.countActiveNonRootHoldersInOrganisation("ORG_ADMIN", home.getId()) == 0) {
            throw new ConflictException("Give at least one of " + home.getName()
                    + "'s staff the Organisation administrator role first, so they still have "
                    + "an administrator of their own.");
        }

        var moved = provisioning.provisionPlatform(operator.getId(), home.getDefaultTimeZone());

        audit.record(AuditEvent.of(AuditActions.ORG_PLATFORM_CREATE, "organisations",
                        moved.organisationId(), null)
                .detail(java.util.Map.of(
                        "platformOrganisationId", String.valueOf(moved.organisationId()),
                        "previousOrganisationId", String.valueOf(moved.previousOrganisationId()),
                        "operatorUserId", String.valueOf(operator.getId()))));

        // The guard's cache must learn the new platform organisation once this commits.
        org.springframework.transaction.support.TransactionSynchronizationManager
                .registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        platformRegistry.reload();
                    }
                });

        return organisations.findScopedById(moved.organisationId())
                .map(OrganisationDto::from)
                .orElseThrow(() -> new NotFoundException("Organisation was not created."));
    }

    @Override
    public List<OrganisationDto> list() {
        RequestContext.Principal principal = RequestContext.get();
        if (principal != null && principal.organisationId() != null) {
            return organisations.findAllVisibleTo(principal.organisationId()).stream()
                    .map(OrganisationDto::from)
                    .toList();
        }
        return organisations.findAll(Sort.by("name")).stream()
                .map(OrganisationDto::from)
                .toList();
    }
}
