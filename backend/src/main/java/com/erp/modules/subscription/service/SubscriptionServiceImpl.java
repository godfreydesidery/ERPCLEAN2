package com.erp.modules.subscription.service;

import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.subscription.domain.dto.LockedModuleDto;
import com.erp.modules.subscription.domain.dto.PlanCatalogueDto;
import com.erp.modules.subscription.domain.dto.RecordSubscriptionPaymentRequest;
import com.erp.modules.subscription.domain.dto.SubscriptionSummaryDto;
import com.erp.modules.subscription.domain.dto.TenantSubscriptionDto;
import com.erp.modules.subscription.domain.dto.UpdateTenantSubscriptionRequest;
import com.erp.modules.subscription.domain.entity.OrganisationSubscription;
import com.erp.modules.subscription.domain.entity.SubscriptionInvoice;
import com.erp.modules.subscription.domain.entity.SubscriptionPayment;
import com.erp.modules.subscription.domain.enums.AddOn;
import com.erp.modules.subscription.domain.enums.CapResource;
import com.erp.modules.subscription.domain.enums.InvoiceStatus;
import com.erp.modules.subscription.domain.enums.PlanCode;
import com.erp.modules.subscription.domain.enums.PlanModule;
import com.erp.modules.subscription.repository.OrganisationSubscriptionRepository;
import com.erp.modules.subscription.repository.SubscriptionInvoiceRepository;
import com.erp.modules.subscription.repository.SubscriptionPaymentRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.PlatformOrganisationRegistry;
import com.erp.platform.security.RequestContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SubscriptionServiceImpl implements SubscriptionService {

    /** D-7: a new tenant's trial length. */
    static final int TRIAL_DAYS = 14;

    private final OrganisationSubscriptionRepository subscriptions;
    private final SubscriptionPaymentRepository payments;
    private final OrganisationRepository organisations;
    private final PlatformOrganisationRegistry platformRegistry;
    private final SubscriptionGate gate;
    private final AuditService audit;
    private final SubscriptionInvoiceRepository invoices;
    private final SubscriptionInvoicing invoicing;
    private final SubscriptionBillingEmails emails;
    private final SubscriptionPaymentMethodService paymentMethods;

    public SubscriptionServiceImpl(OrganisationSubscriptionRepository subscriptions,
                                   SubscriptionPaymentRepository payments,
                                   OrganisationRepository organisations,
                                   PlatformOrganisationRegistry platformRegistry,
                                   SubscriptionGate gate,
                                   AuditService audit,
                                   SubscriptionInvoiceRepository invoices,
                                   SubscriptionInvoicing invoicing,
                                   SubscriptionBillingEmails emails,
                                   SubscriptionPaymentMethodService paymentMethods) {
        this.subscriptions = subscriptions;
        this.payments = payments;
        this.organisations = organisations;
        this.platformRegistry = platformRegistry;
        this.gate = gate;
        this.audit = audit;
        this.invoices = invoices;
        this.invoicing = invoicing;
        this.emails = emails;
        this.paymentMethods = paymentMethods;
    }

    @Override
    public PlanCatalogueDto catalogue() {
        return PlanCatalogueDto.current();
    }

    @Override
    public TenantSubscriptionDto get(String organisationUid) {
        Organisation org = requireTenant(organisationUid);
        return toDto(org, subscriptions.findByOrganisationId(org.getId()).orElse(null));
    }

    @Override
    @Transactional
    public TenantSubscriptionDto update(String organisationUid,
                                        UpdateTenantSubscriptionRequest r) {
        Organisation org = requireTenant(organisationUid);
        Long actor = actorId();
        Optional<OrganisationSubscription> existing =
                subscriptions.findByOrganisationId(org.getId());
        OrganisationSubscription sub = existing.orElseGet(
                () -> new OrganisationSubscription(org.getId(), r.planCode(), actor));
        // ADR-0074: Mobile POS sells from the OrbixHQ app, so it is sold only on top of it.
        if (Boolean.TRUE.equals(r.addOnMobilePos()) && !r.addOnOrbixHq()) {
            throw new IllegalArgumentException(
                    "Mobile POS needs the OrbixHQ app add-on. Turn on OrbixHQ first.");
        }
        // Absent = keep what the tenant has; it can never outlive OrbixHQ.
        boolean mobilePos = r.addOnOrbixHq() && (r.addOnMobilePos() != null
                ? r.addOnMobilePos()
                : existing.map(OrganisationSubscription::isAddOnMobilePos).orElse(false));
        String before = existing.map(SubscriptionServiceImpl::describe).orElse("none");
        String billingBefore = existing.map(SubscriptionServiceImpl::billingTerms).orElse(null);
        sub.changeTerms(r.planCode(), r.addOnRestaurant(), r.addOnOrbixHq(), mobilePos,
                r.billingCycle(),
                r.trialEndsOn(), r.paidUntil(), r.graceDays(), r.readOnlyDays(),
                r.maxUsersOverride(), r.maxBranchesOverride(), r.maxTillsOverride(),
                r.maxCompaniesOverride(), r.maxProductsOverride(), blankToNull(r.notes()), actor);
        String contractCurrency = blankToNull(r.contractCurrency());
        sub.contract(r.contractAmount(),
                contractCurrency == null ? null : contractCurrency.toUpperCase(Locale.ROOT), actor);
        sub = subscriptions.save(sub);
        gate.evict(org.getId());
        // ADR-0075 D-2: an open invoice priced on the old terms is wrong now. Void it; the operator
        // (or the nightly run) issues the next one on the new terms.
        if (billingBefore != null && !billingBefore.equals(billingTerms(sub))) {
            invoicing.voidOpen(org.getId(), "The subscription terms changed.", actor);
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("before", before);
        detail.put("after", describe(sub));
        audit.record(AuditEvent.of(AuditActions.ORG_SUBSCRIPTION_CHANGE, "organisations",
                org.getId(), org.getUid()).detail(detail));
        return toDto(org, sub);
    }

    @Override
    @Transactional
    public TenantSubscriptionDto recordPayment(String organisationUid,
                                               RecordSubscriptionPaymentRequest r) {
        Organisation org = requireTenant(organisationUid);
        OrganisationSubscription sub = subscriptions.findByOrganisationId(org.getId())
                .orElseThrow(() -> new ConflictException(
                        "Assign a plan to this tenant before recording a payment."));
        LocalDate today = LocalDate.now(gate.zoneOf(org.getId()));
        if (r.paidOn().isAfter(today)) {
            throw new IllegalArgumentException("The payment date cannot be in the future.");
        }
        String currency = r.currencyCode().toUpperCase(Locale.ROOT);
        Long actor = actorId();
        LocalDate previous = sub.getPaidUntil();

        SubscriptionInvoice invoice = null;
        LocalDate paidUntil;
        if (r.invoiceUid() != null && !r.invoiceUid().isBlank()) {
            // ADR-0075 D-2: a payment against an invoice settles exactly that invoice.
            invoice = invoices.findByUid(r.invoiceUid().trim())
                    .filter(i -> i.getOrganisationId().equals(org.getId()))
                    .orElseThrow(() -> new NotFoundException("Invoice not found."));
            if (!invoice.isOpen()) {
                throw new ConflictException("Invoice " + invoice.getInvoiceNo() + " is "
                        + invoice.getStatus().name().toLowerCase(Locale.ROOT) + ".");
            }
            if (!invoice.getCurrencyCode().equals(currency)
                    || invoice.getTotal().compareTo(r.amount()) != 0) {
                throw new IllegalArgumentException("A payment against invoice "
                        + invoice.getInvoiceNo() + " must be its total, "
                        + invoice.getCurrencyCode() + " " + invoice.getTotal().toPlainString()
                        + ".");
            }
            paidUntil = invoice.getPeriodEnd();
        } else {
            if (r.paidUntil() == null) {
                throw new IllegalArgumentException(
                        "Enter the paid-until date, or choose the invoice this payment settles.");
            }
            paidUntil = r.paidUntil();
            if (paidUntil.isBefore(r.paidOn())) {
                throw new IllegalArgumentException("Paid until cannot be before the payment date.");
            }
            if (previous != null && paidUntil.isBefore(previous)
                    && !Boolean.TRUE.equals(r.allowEarlierPaidUntil())) {
                throw new ConflictException("Paid until would move back from " + previous + " to "
                        + paidUntil + ". Confirm that this is intended.");
            }
        }

        SubscriptionPayment payment = payments.save(new SubscriptionPayment(org.getId(),
                r.amount(), currency, r.paidOn(), paidUntil,
                blankToNull(r.reference()), blankToNull(r.note()), actor,
                invoice == null ? null : invoice.getId()));
        if (invoice != null) {
            invoice.markPaid(r.paidOn(), actor);
            invoices.save(invoice);
        } else if (!paidUntil.equals(previous)) {
            // The open invoice was for the period after the old paid-until: no longer right.
            invoicing.voidOpen(org.getId(),
                    "Paid until changed by a payment recorded without this invoice.", actor);
        }
        sub.paidUntil(paidUntil, actor);
        subscriptions.save(sub);
        gate.evict(org.getId());

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("paymentUid", payment.getUid());
        detail.put("amount", payment.getAmount().toPlainString());
        detail.put("currency", payment.getCurrencyCode());
        detail.put("paidOn", payment.getPaidOn().toString());
        detail.put("paidUntilBefore", String.valueOf(previous));
        detail.put("paidUntilAfter", payment.getPaidUntil().toString());
        if (invoice != null) {
            detail.put("invoiceNo", invoice.getInvoiceNo());
        }
        audit.record(AuditEvent.of(AuditActions.ORG_SUBSCRIPTION_PAYMENT, "organisations",
                org.getId(), org.getUid()).detail(detail));
        if (payment.getAmount().signum() > 0) {   // zero = free time given, not money received
            emails.payment(payment, invoice, org, null);
        }
        return toDto(org, sub);
    }

    @Override
    @Transactional
    public void startTrial(Long organisationId, PlanCode plan, boolean restaurant,
                           boolean orbixHq) {
        if (subscriptions.findByOrganisationId(organisationId).isPresent()) {
            return;
        }
        OrganisationSubscription sub = new OrganisationSubscription(organisationId, plan,
                actorId());
        // "Today" in the new organisation's own time zone, read from the row provisioning just wrote.
        LocalDate today = LocalDate.now(gate.zoneOf(organisationId));
        sub.startTrial(today.plusDays(TRIAL_DAYS), restaurant, orbixHq);
        subscriptions.save(sub);
        gate.evict(organisationId);
    }

    @Override
    public Optional<SubscriptionSummaryDto> summaryFor(Long organisationId) {
        return gate.entitlementOf(organisationId).map(e -> {
            Optional<SubscriptionInvoice> open =
                    invoices.findFirstByOrganisationIdAndStatus(organisationId, InvoiceStatus.OPEN);
            return new SubscriptionSummaryDto(
                    e.plan().name(), e.plan().displayName(),
                    gate.stageOf(organisationId).name(), e.dueDate(), e.readOnlyFrom(),
                    e.suspendedFrom(), e.restaurant(), e.orbixHq(), e.has(AddOn.MOBILE_POS),
                    lockedModules(e),
                    open.map(SubscriptionInvoice::getInvoiceNo).orElse(null),
                    open.map(SubscriptionInvoice::getTotal).orElse(null),
                    open.map(SubscriptionInvoice::getCurrencyCode).orElse(null));
        });
    }

    /** The modules {@code e} does not include, with the rule that maps codes to them (D-3). */
    static List<LockedModuleDto> lockedModules(Entitlement e) {
        List<LockedModuleDto> locked = new ArrayList<>();
        for (PlanModule m : PlanModule.values()) {
            if (e.includes(m)) {
                continue;
            }
            List<String> prefixes = m.patterns().stream().filter(p -> p.endsWith(".")).toList();
            List<String> codes = m.patterns().stream().filter(p -> !p.endsWith(".")).toList();
            locked.add(new LockedModuleDto(m.name(), m.displayName(), m.availableOn(), prefixes,
                    codes, m.exceptions()));
        }
        return locked;
    }

    // -------------------------------------------------------------------------

    /** Platform operator only; the platform organisation itself has no subscription. */
    private Organisation requireTenant(String organisationUid) {
        RequestContext.Principal caller = RequestContext.get();
        // NOT FOUND rather than FORBIDDEN, as for the other tenant-console reads: no existence oracle.
        if (caller == null || !caller.root()) {
            throw new NotFoundException("Organisation not found.");
        }
        Organisation org = organisations.findByUid(organisationUid)
                .orElseThrow(() -> new NotFoundException("Organisation not found."));
        if (platformRegistry.isPlatform(org.getId())) {
            throw new ConflictException("The platform organisation has no subscription.");
        }
        return org;
    }

    private TenantSubscriptionDto toDto(Organisation org, OrganisationSubscription sub) {
        Map<CapResource, Integer> inUse = new HashMap<>();
        for (CapResource c : CapResource.values()) {
            inUse.put(c, Math.toIntExact(gate.inUse(org.getId(), c)));
        }
        if (sub == null) {
            List<TenantSubscriptionDto.CapUsage> caps = Arrays.stream(CapResource.values())
                    .map(c -> new TenantSubscriptionDto.CapUsage(c.name(), null, null, null,
                            inUse.get(c)))
                    .toList();
            List<PlanCatalogueDto.ModuleDto> all = Arrays.stream(PlanModule.values())
                    .map(PlanCatalogueDto.ModuleDto::of).toList();
            return new TenantSubscriptionDto(org.getUid(), org.getName(), false, null, null,
                    false, false, false, null, null, null, 7, 7, null, null, null, "UNRESTRICTED",
                    null, null, null, caps, all, List.of(), List.of(), null,
                    paymentMethods.active());
        }
        Entitlement e = Entitlement.of(sub, gate.zoneOf(org.getId()));
        List<TenantSubscriptionDto.CapUsage> caps = Arrays.stream(CapResource.values())
                .map(c -> new TenantSubscriptionDto.CapUsage(c.name(), e.plan().cap(c),
                        e.override(c), e.cap(c), inUse.get(c)))
                .toList();
        List<PlanCatalogueDto.ModuleDto> modules = Arrays.stream(PlanModule.values())
                .filter(e::includes).map(PlanCatalogueDto.ModuleDto::of).toList();
        List<TenantSubscriptionDto.Payment> history =
                payments.findByOrganisationIdOrderByPaidOnDescIdDesc(org.getId()).stream()
                        .map(p -> new TenantSubscriptionDto.Payment(p.getUid(), p.getAmount(),
                                p.getCurrencyCode(), p.getPaidOn(), p.getPaidUntil(),
                                p.getReference(), p.getNote(), p.getCreatedAt(),
                                p.getCreatedBy() == null ? null
                                        : subscriptions.usernameOf(p.getCreatedBy()).orElse(null)))
                        .toList();
        return new TenantSubscriptionDto(org.getUid(), org.getName(), true, e.plan().name(),
                e.plan().displayName(), e.restaurant(), e.orbixHq(), e.has(AddOn.MOBILE_POS),
                sub.getBillingCycle().name(),
                sub.getTrialEndsOn(), sub.getPaidUntil(), sub.getGraceDays(),
                sub.getReadOnlyDays(), sub.getNotes(), sub.getContractAmount(),
                sub.getContractCurrency(),
                e.stageOn(LocalDate.now(e.zone())).name(), e.dueDate(), e.readOnlyFrom(),
                e.suspendedFrom(), caps, modules, history,
                invoices.findByOrganisationIdOrderByPeriodStartDescIdDesc(org.getId()).stream()
                        .map(i -> SubscriptionInvoicing.toDto(i, org)).toList(),
                sub.getBillingEmail(), paymentMethods.active());
    }

    private static String describe(OrganisationSubscription s) {
        return s.getPlanCode().name()
                + (s.isAddOnRestaurant() ? "+RESTAURANT" : "")
                + (s.isAddOnOrbixHq() ? "+ORBIXHQ" : "")
                + (s.isAddOnMobilePos() ? "+MOBILE_POS" : "")
                + " cycle=" + s.getBillingCycle()
                + " trialEndsOn=" + s.getTrialEndsOn()
                + " paidUntil=" + s.getPaidUntil()
                + " grace=" + s.getGraceDays() + " readOnly=" + s.getReadOnlyDays()
                + " caps(u/b/t/c)=" + s.getMaxUsersOverride() + "/" + s.getMaxBranchesOverride()
                + "/" + s.getMaxTillsOverride() + "/" + s.getMaxCompaniesOverride()
                + " products=" + s.getMaxProductsOverride()
                + " contract=" + (s.getContractAmount() == null ? "none"
                        : s.getContractCurrency() + " " + s.getContractAmount().toPlainString());
    }

    /** What an invoice is priced and dated on: a change to any of it voids the open invoice. */
    private static String billingTerms(OrganisationSubscription s) {
        return s.getPlanCode() + "|" + s.isAddOnRestaurant() + "|" + s.isAddOnOrbixHq() + "|"
                + s.isAddOnMobilePos() + "|" + s.getBillingCycle() + "|" + s.getTrialEndsOn()
                + "|" + s.getPaidUntil() + "|"
                + (s.getContractAmount() == null ? "-" : s.getContractAmount().stripTrailingZeros()
                        .toPlainString()) + "|" + s.getContractCurrency();
    }

    private static Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p == null ? null : p.userId();
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
