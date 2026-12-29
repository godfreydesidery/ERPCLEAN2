package com.erp.modules.subscription.service;

import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.subscription.domain.dto.BillingEmailRequest;
import com.erp.modules.subscription.domain.dto.CreateUpgradeRequest;
import com.erp.modules.subscription.domain.dto.DueTenantDto;
import com.erp.modules.subscription.domain.dto.HandleUpgradeRequest;
import com.erp.modules.subscription.domain.dto.IssueInvoiceRequest;
import com.erp.modules.subscription.domain.dto.IssueOneOffInvoiceRequest;
import com.erp.modules.subscription.domain.dto.IssueSmsInvoiceRequest;
import com.erp.modules.subscription.domain.dto.MySubscriptionDto;
import com.erp.modules.subscription.domain.dto.PlanCatalogueDto;
import com.erp.modules.subscription.domain.dto.SavePricesRequest;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoicePrintDto;
import com.erp.modules.subscription.domain.dto.SubscriptionNoticePayload;
import com.erp.modules.subscription.domain.dto.SubscriptionOperatorSummaryPayload;
import com.erp.modules.subscription.domain.dto.SubscriptionOverviewDto;
import com.erp.modules.subscription.domain.dto.SubscriptionPriceDto;
import com.erp.modules.subscription.domain.dto.TenantSubscriptionDto;
import com.erp.modules.subscription.domain.dto.UpgradeRequestDto;
import com.erp.modules.subscription.domain.dto.VoidInvoiceRequest;
import com.erp.modules.subscription.domain.entity.OrganisationSubscription;
import com.erp.modules.subscription.domain.entity.SubscriptionInvoice;
import com.erp.modules.subscription.domain.entity.SubscriptionPayment;
import com.erp.modules.subscription.domain.entity.SubscriptionPrice;
import com.erp.modules.subscription.domain.entity.SubscriptionUpgradeRequest;
import com.erp.modules.subscription.domain.enums.AddOn;
import com.erp.modules.subscription.domain.enums.BillableItem;
import com.erp.modules.subscription.domain.enums.CapResource;
import com.erp.modules.subscription.domain.enums.InvoiceStatus;
import com.erp.modules.subscription.domain.enums.PlanModule;
import com.erp.modules.subscription.domain.enums.SubscriptionStage;
import com.erp.modules.subscription.domain.enums.UpgradeRequestStatus;
import com.erp.modules.subscription.repository.OrganisationSubscriptionRepository;
import com.erp.modules.subscription.repository.SubscriptionInvoiceRepository;
import com.erp.modules.subscription.repository.SubscriptionPaymentRepository;
import com.erp.modules.subscription.repository.SubscriptionPriceRepository;
import com.erp.modules.subscription.repository.SubscriptionUpgradeRequestRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.events.DomainEventRepository;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.PlatformOrganisationRegistry;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Prices, invoices, reminders and upgrade requests (ADR-0075). */
@Service
@Transactional(readOnly = true)
public class SubscriptionBillingServiceImpl implements SubscriptionBillingService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionBillingServiceImpl.class);

    private final OrganisationSubscriptionRepository subscriptions;
    private final SubscriptionPriceRepository prices;
    private final SubscriptionInvoiceRepository invoices;
    private final SubscriptionPaymentRepository payments;
    private final SubscriptionUpgradeRequestRepository upgradeRequests;
    private final OrganisationRepository organisations;
    private final PlatformOrganisationRegistry platformRegistry;
    private final SubscriptionGate gate;
    private final SubscriptionInvoicing invoicing;
    private final OutboxPublisher outbox;
    private final DomainEventRepository events;
    private final AuditService audit;
    private final TransactionTemplate perTenant;
    private final int invoiceLeadDays;
    private final SubscriptionBillingEmails emails;
    private final SubscriptionPaymentMethodService paymentMethods;
    private final SubscriptionHistory history;
    private final OneOffInvoicing oneOff;
    private final SmsBundleService smsBundles;

    public SubscriptionBillingServiceImpl(OrganisationSubscriptionRepository subscriptions,
                                          SubscriptionPriceRepository prices,
                                          SubscriptionInvoiceRepository invoices,
                                          SubscriptionPaymentRepository payments,
                                          SubscriptionUpgradeRequestRepository upgradeRequests,
                                          OrganisationRepository organisations,
                                          PlatformOrganisationRegistry platformRegistry,
                                          SubscriptionGate gate, SubscriptionInvoicing invoicing,
                                          OutboxPublisher outbox, DomainEventRepository events,
                                          AuditService audit,
                                          SubscriptionBillingEmails emails,
                                          SubscriptionPaymentMethodService paymentMethods,
                                          SubscriptionHistory history, OneOffInvoicing oneOff,
                                          SmsBundleService smsBundles,
                                          PlatformTransactionManager transactionManager,
                                          @Value("${erp.subscriptions.invoice-lead-days:7}")
                                          int invoiceLeadDays) {
        this.subscriptions = subscriptions;
        this.prices = prices;
        this.invoices = invoices;
        this.payments = payments;
        this.upgradeRequests = upgradeRequests;
        this.organisations = organisations;
        this.platformRegistry = platformRegistry;
        this.gate = gate;
        this.invoicing = invoicing;
        this.outbox = outbox;
        this.events = events;
        this.audit = audit;
        this.emails = emails;
        this.paymentMethods = paymentMethods;
        this.history = history;
        this.oneOff = oneOff;
        this.smsBundles = smsBundles;
        this.perTenant = new TransactionTemplate(transactionManager);
        this.invoiceLeadDays = Math.max(0, invoiceLeadDays);
    }

    // =========================================================================
    // Platform operator
    // =========================================================================

    @Override
    public List<SubscriptionPriceDto> prices() {
        requireOperator();
        return prices.findAllByOrderByItemAscBillingCycleAsc().stream()
                .map(SubscriptionBillingServiceImpl::toDto).toList();
    }

    @Override
    @Transactional
    public List<SubscriptionPriceDto> savePrices(SavePricesRequest request) {
        requireOperator();
        Long actor = actorId();
        List<String> changes = new ArrayList<>();
        for (SavePricesRequest.Row row : request.prices()) {
            if (!row.billingCycle().listed()) {
                throw new IllegalArgumentException(
                        "A custom billing cycle has no list price. Set a contract price instead.");
            }
            String currency = row.currencyCode().toUpperCase(Locale.ROOT);
            Optional<SubscriptionPrice> existing =
                    prices.findByItemAndBillingCycle(row.itemCode(), row.billingCycle());
            String key = row.itemCode().name() + "/" + row.billingCycle().name();
            if (row.amount() == null) {
                existing.ifPresent(p -> {
                    prices.delete(p);
                    changes.add(key + ": removed");
                });
                continue;
            }
            if (existing.isPresent()) {
                SubscriptionPrice p = existing.get();
                if (p.getCurrencyCode().equals(currency)
                        && p.getAmount().compareTo(row.amount()) == 0) {
                    continue;
                }
                changes.add(key + ": " + p.getCurrencyCode() + " " + p.getAmount().toPlainString()
                        + " -> " + currency + " " + row.amount().toPlainString());
                p.reprice(currency, row.amount(), actor);
                prices.save(p);
            } else {
                prices.save(new SubscriptionPrice(row.itemCode(), row.billingCycle(), currency,
                        row.amount(), actor));
                changes.add(key + ": " + currency + " " + row.amount().toPlainString());
            }
        }
        if (!changes.isEmpty()) {
            audit.record(AuditEvent.of(AuditActions.ORG_SUBSCRIPTION_PRICE_CHANGE,
                    "subscription_prices").detail(Map.of("changes", changes)));
        }
        return prices.findAllByOrderByItemAscBillingCycleAsc().stream()
                .map(SubscriptionBillingServiceImpl::toDto).toList();
    }

    @Override
    @Transactional
    public SubscriptionInvoiceDto issueInvoice(String organisationUid, IssueInvoiceRequest request) {
        Organisation org = requireTenant(organisationUid);
        OrganisationSubscription sub = subscriptions.findByOrganisationId(org.getId())
                .orElseThrow(() -> new ConflictException(
                        "Assign a plan to this tenant before issuing an invoice."));
        LocalDate today = LocalDate.now(gate.zoneOf(org.getId()));
        SubscriptionInvoice invoice = invoicing.issue(sub, today,
                request == null ? null : request.periodEnd(), true, actorId()).orElseThrow();
        return history.toDto(invoice, org);
    }

    @Override
    @Transactional
    public SubscriptionInvoiceDto issueOneOffInvoice(String organisationUid,
                                                     IssueOneOffInvoiceRequest request) {
        Organisation org = requireTenant(organisationUid);
        return history.toDto(oneOff.issue(org, request, actorId()), org);
    }

    @Override
    @Transactional
    public SubscriptionInvoiceDto issueSmsInvoice(String organisationUid,
                                                  IssueSmsInvoiceRequest request) {
        Organisation org = requireTenant(organisationUid);
        return history.toDto(oneOff.issueSms(org, request, actorId()), org);
    }

    @Override
    public List<SubscriptionInvoiceDto> unpaidOneOffInvoices() {
        requireOperator();
        List<SubscriptionInvoice> open = openOneOff();
        Map<Long, Organisation> orgs = organisations.findAllById(open.stream()
                        .map(SubscriptionInvoice::getOrganisationId).distinct().toList())
                .stream().collect(Collectors.toMap(Organisation::getId, Function.identity()));
        Map<Long, BigDecimal> paid = history.paidOn(open);
        return open.stream().map(i -> SubscriptionHistory.toDto(i,
                orgs.get(i.getOrganisationId()), paid)).toList();
    }

    /** Longest overdue first. */
    private List<SubscriptionInvoice> openOneOff() {
        return invoices.findByStatus(InvoiceStatus.OPEN).stream()
                .filter(i -> !i.isSubscription())
                .sorted(Comparator.comparing(SubscriptionInvoice::getDueOn)
                        .thenComparing(SubscriptionInvoice::getId))
                .toList();
    }

    @Override
    @Transactional
    public SubscriptionInvoiceDto voidInvoice(String invoiceUid, VoidInvoiceRequest request) {
        requireOperator();
        SubscriptionInvoice invoice = invoices.lockByUid(invoiceUid)
                .orElseThrow(() -> new NotFoundException("Invoice not found."));
        if (!invoice.isOpen()) {
            throw new ConflictException("Invoice " + invoice.getInvoiceNo() + " is "
                    + invoice.getStatus().name().toLowerCase(Locale.ROOT)
                    + "; only an open invoice can be voided.");
        }
        oneOff.requireNoPayments(invoice);
        String reason = request.reason().trim();
        invoice.voidIt(reason, actorId());
        invoices.save(invoice);
        invoicing.recordVoid(invoice, reason);
        return history.toDto(invoice,
                organisationOf(invoice.getOrganisationId()));
    }

    @Override
    public SubscriptionInvoiceDto invoice(String invoiceUid) {
        SubscriptionInvoice invoice = requireInvoice(invoiceUid);
        return history.toDto(invoice,
                organisationOf(invoice.getOrganisationId()));
    }

    @Override
    public SubscriptionInvoicePrintDto invoicePrint(String invoiceUid) {
        SubscriptionInvoice invoice = requireInvoice(invoiceUid);
        return emails.print(invoice, organisationOf(invoice.getOrganisationId()));
    }

    @Override
    @Transactional
    public void emailInvoice(String invoiceUid) {
        SubscriptionInvoice invoice = requireInvoice(invoiceUid);
        if (invoice.getStatus() == InvoiceStatus.VOID) {
            throw new ConflictException("Invoice " + invoice.getInvoiceNo()
                    + " is void, so it cannot be sent.");
        }
        requireRaised(emails.invoice(invoice, organisationOf(invoice.getOrganisationId()),
                actorId()));
    }

    @Override
    @Transactional
    public void emailPayment(String organisationUid, String paymentUid) {
        Organisation org = requireTenant(organisationUid);
        SubscriptionPayment payment = payments.findByUid(paymentUid)
                .filter(p -> p.getOrganisationId().equals(org.getId()))
                .orElseThrow(() -> new NotFoundException("Payment not found."));
        if (payment.getCancelledAt() != null) {
            throw new ConflictException("This payment is cancelled, so it cannot be confirmed.");
        }
        SubscriptionInvoice settled = payment.getInvoiceId() == null ? null
                : invoices.findAllById(List.of(payment.getInvoiceId())).stream().findFirst()
                        .orElse(null);
        requireRaised(emails.payment(payment, settled, org, actorId()));
    }

    @Override
    @Transactional
    public void setBillingEmail(String organisationUid, BillingEmailRequest request) {
        changeBillingEmail(requireTenant(organisationUid), request);
    }

    private void changeBillingEmail(Organisation org, BillingEmailRequest request) {
        OrganisationSubscription sub = subscriptions.findByOrganisationId(org.getId())
                .orElseThrow(() -> new ConflictException(
                        "There is no subscription plan yet. Until there is one, invoices go to the "
                                + "administrators."));
        String before = sub.getBillingEmail();
        String after = blankToNull(request.billingEmail());
        if (Objects.equals(before, after)) {
            return;
        }
        sub.billingEmail(after, actorId());
        subscriptions.save(sub);
        audit.record(AuditEvent.of(AuditActions.ORG_SUBSCRIPTION_BILLING_EMAIL_CHANGE,
                "organisations", org.getId(), org.getUid()).detail(Map.of(
                        "before", String.valueOf(before), "after", String.valueOf(after))));
    }

    private SubscriptionInvoice requireInvoice(String invoiceUid) {
        requireOperator();
        return invoices.findByUid(invoiceUid)
                .orElseThrow(() -> new NotFoundException("Invoice not found."));
    }

    private static void requireRaised(boolean raised) {
        if (!raised) {
            throw new ConflictException("This tenant has no active company, so nothing was sent.");
        }
    }

    @Override
    public List<DueTenantDto> dueList(int days) {
        requireOperator();
        return computeDueList(Math.max(0, Math.min(days, 366)));
    }

    private List<DueTenantDto> computeDueList(int days) {
        List<OrganisationSubscription> all = subscriptions.findAll();
        Map<Long, Organisation> orgs = organisationsOf(all);
        Map<Long, SubscriptionInvoice> open = openInvoicesByOrg();
        List<DueTenantDto> due = new ArrayList<>();
        for (OrganisationSubscription sub : all) {
            Organisation org = orgs.get(sub.getOrganisationId());
            if (org == null || platformRegistry.isPlatform(org.getId())) {
                continue;
            }
            Entitlement e = Entitlement.of(sub, gate.zoneOf(org.getId()));
            LocalDate dueDate = e.dueDate();
            if (dueDate == null) {
                continue;
            }
            LocalDate today = LocalDate.now(e.zone());
            SubscriptionStage stage = e.stageOn(today);
            int daysToDue = (int) ChronoUnit.DAYS.between(today, dueDate);
            boolean lapsed = stage == SubscriptionStage.GRACE
                    || stage == SubscriptionStage.READ_ONLY
                    || stage == SubscriptionStage.SUSPENDED;
            if (!lapsed && daysToDue > days) {
                continue;
            }
            SubscriptionInvoice inv = open.get(org.getId());
            String problem = inv == null ? invoicing.quote(sub).problem() : null;
            due.add(new DueTenantDto(org.getUid(), org.getName(), e.plan().displayName(),
                    stage.name(), dueDate, daysToDue, e.readOnlyFrom(), e.suspendedFrom(),
                    inv == null ? null : inv.getUid(), inv == null ? null : inv.getInvoiceNo(),
                    inv == null ? null : inv.getTotal(),
                    inv == null ? null : inv.getCurrencyCode(), problem));
        }
        due.sort(Comparator.comparing(DueTenantDto::dueDate)
                .thenComparing(DueTenantDto::organisationName,
                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        return due;
    }

    @Override
    public SubscriptionOverviewDto overview() {
        requireOperator();
        List<OrganisationSubscription> all = subscriptions.findAll();
        Map<String, BigDecimal> mrr = new TreeMap<>();
        Map<String, Long> byStage = new LinkedHashMap<>();
        for (SubscriptionStage s : SubscriptionStage.values()) {
            byStage.put(s.name(), 0L);
        }
        long withoutPrice = 0;
        for (OrganisationSubscription sub : all) {
            if (platformRegistry.isPlatform(sub.getOrganisationId())) {
                continue;
            }
            Entitlement e = Entitlement.of(sub, gate.zoneOf(sub.getOrganisationId()));
            SubscriptionStage stage = e.stageOn(LocalDate.now(e.zone()));
            byStage.merge(stage.name(), 1L, Long::sum);
            if (stage == SubscriptionStage.SUSPENDED) {
                continue;
            }
            SubscriptionInvoicing.Quote quote = invoicing.quote(sub);
            if (quote.problem() != null) {
                withoutPrice++;
                continue;
            }
            // Recurring revenue counts paying tenants only, at their price per month (excl. VAT).
            int months = sub.getBillingCycle().months();
            if (months <= 0 || stage == SubscriptionStage.TRIAL
                    || stage == SubscriptionStage.UNRESTRICTED) {
                continue;
            }
            BigDecimal perPeriod = quote.charges().stream()
                    .map(c -> c.amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
            mrr.merge(quote.currency(),
                    perPeriod.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP),
                    BigDecimal::add);
        }
        Map<String, BigDecimal> outstanding = new TreeMap<>();
        List<SubscriptionInvoice> unpaid = invoices.findByStatus(InvoiceStatus.OPEN);
        Map<Long, BigDecimal> paid = history.paidOn(unpaid);
        for (SubscriptionInvoice inv : unpaid) {
            outstanding.merge(inv.getCurrencyCode(), SubscriptionHistory.balance(inv, paid),
                    BigDecimal::add);
        }
        long openRequests =
                upgradeRequests.findByStatusOrderByCreatedAtAsc(UpgradeRequestStatus.OPEN).size();
        return new SubscriptionOverviewDto(money(mrr), money(outstanding), byStage, openRequests,
                withoutPrice);
    }

    @Override
    public List<UpgradeRequestDto> upgradeRequests(boolean openOnly) {
        requireOperator();
        List<SubscriptionUpgradeRequest> rows = openOnly
                ? upgradeRequests.findByStatusOrderByCreatedAtAsc(UpgradeRequestStatus.OPEN)
                : upgradeRequests.findTop50ByOrderByCreatedAtDesc();
        Map<Long, Organisation> orgs = organisations.findAllById(rows.stream()
                        .map(SubscriptionUpgradeRequest::getOrganisationId).distinct().toList())
                .stream().collect(Collectors.toMap(Organisation::getId, Function.identity()));
        return rows.stream().map(r -> toDto(r, orgs.get(r.getOrganisationId()))).toList();
    }

    @Override
    @Transactional
    public UpgradeRequestDto handleUpgradeRequest(String uid, HandleUpgradeRequest request) {
        requireOperator();
        SubscriptionUpgradeRequest r = upgradeRequests.findByUid(uid)
                .orElseThrow(() -> new NotFoundException("Request not found."));
        if (r.getStatus() != UpgradeRequestStatus.OPEN) {
            throw new ConflictException("This request has already been handled.");
        }
        if (request.status() == UpgradeRequestStatus.OPEN) {
            throw new IllegalArgumentException("Mark the request done or declined.");
        }
        r.handle(request.status(), blankToNull(request.note()), actorId());
        upgradeRequests.save(r);
        Organisation org = organisationOf(r.getOrganisationId());
        if (org != null) {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("requestUid", r.getUid());
            detail.put("module", String.valueOf(r.getModuleCode()));
            detail.put("outcome", r.getStatus().name());
            audit.record(AuditEvent.of(AuditActions.ORG_SUBSCRIPTION_UPGRADE_HANDLE,
                    "organisations", org.getId(), org.getUid()).detail(detail));
        }
        return toDto(r, org);
    }

    // =========================================================================
    // The nightly run (D-2, D-5)
    // =========================================================================

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public List<String> runLifecycle(LocalDate today) {
        List<OrganisationSubscription> all;
        try {
            all = subscriptions.findAll();
        } catch (RuntimeException ex) {
            log.warn("Subscription run: could not list subscriptions.", ex);
            return List.of();
        }
        List<String> done = new ArrayList<>();
        for (OrganisationSubscription sub : all) {
            Long orgId = sub.getOrganisationId();
            if (platformRegistry.isPlatform(orgId)) {
                continue;
            }
            asSystem(orgId, companyId -> done.addAll(runFor(orgId, companyId, today)));
        }
        done.addAll(remindOfOneOffInvoices(today));
        try {
            perTenant.executeWithoutResult(tx -> publishOperatorSummary(today));
        } catch (RuntimeException ex) {
            log.error("Subscription run: the operator summary failed: {}", ex.toString(), ex);
        }
        if (!done.isEmpty()) {
            log.info("Subscription run: {}", String.join("; ", done));
        }
        return done;
    }

    /** Work for one tenant in its own transaction; a failure is logged and the run goes on. */
    private void asSystem(Long orgId, Consumer<Optional<Long>> work) {
        RequestContext.Principal previous = RequestContext.get();
        try {
            Optional<Long> companyId = subscriptions.primaryCompanyId(orgId);
            RequestContext.set(RequestContext.Principal.system(companyId.orElse(null), null));
            perTenant.executeWithoutResult(tx -> work.accept(companyId));
        } catch (RuntimeException ex) {
            log.error("Subscription run failed for organisation={}: {}", orgId, ex.toString(), ex);
        } finally {
            if (previous == null) {
                RequestContext.clear();
            } else {
                RequestContext.set(previous);
            }
        }
    }

    /** ADR-0089: reminders only; an unpaid one-off invoice never limits access. */
    private List<String> remindOfOneOffInvoices(LocalDate asOf) {
        List<SubscriptionInvoice> open;
        try {
            open = openOneOff();
        } catch (RuntimeException ex) {
            log.warn("Subscription run: could not list one-off invoices.", ex);
            return List.of();
        }
        List<String> done = new ArrayList<>();
        for (SubscriptionInvoice listed : open) {
            asSystem(listed.getOrganisationId(), companyId -> {
                // Read again, locked: it may have been paid or voided since the list was made.
                SubscriptionInvoice invoice = invoices.lockById(listed.getId())
                        .filter(SubscriptionInvoice::isOpen).orElse(null);
                String which = invoice == null ? null : OneOffInvoicing.reminder(invoice,
                        asOf != null ? asOf
                                : LocalDate.now(gate.zoneOf(invoice.getOrganisationId())));
                if (which != null && emails.reminder(invoice,
                        organisationOf(invoice.getOrganisationId()), which)) {
                    done.add("org " + invoice.getOrganisationId() + " reminder "
                            + invoice.getInvoiceNo() + " " + which);
                }
            });
        }
        return done;
    }

    /** One tenant, in its own transaction. {@code asOf} null = the tenant's own today. */
    private List<String> runFor(Long orgId, Optional<Long> companyId, LocalDate asOf) {
        OrganisationSubscription sub = subscriptions.findByOrganisationId(orgId).orElse(null);
        if (sub == null) {
            return List.of();
        }
        Entitlement e = Entitlement.of(sub, gate.zoneOf(orgId));
        LocalDate today = asOf != null ? asOf : LocalDate.now(e.zone());
        LocalDate due = e.dueDate();
        if (due == null) {
            return List.of();
        }
        SubscriptionStage stage = e.stageOn(today);
        List<String> lines = new ArrayList<>();

        // 1. Issue the next invoice once it is within the lead time. A suspended tenant is not
        //    invoiced automatically: the operator restarts it ("Issue now" bills from today).
        Optional<SubscriptionInvoice> open =
                invoices.openSubscriptionInvoice(orgId);
        if (open.isEmpty() && stage != SubscriptionStage.SUSPENDED
                && !today.isBefore(due.minusDays(invoiceLeadDays))) {
            open = invoicing.issue(sub, today, null, false, null);
            open.ifPresent(i -> lines.add("org " + orgId + " invoice " + i.getInvoiceNo()));
        }

        // 2. The notice that applies today, published once per key (checked against the outbox).
        String bucket = noticeBucket(stage, (int) ChronoUnit.DAYS.between(today, due));
        if ("due-7".equals(bucket) && open.isPresent()
                && !open.get().getIssuedOn().isBefore(due.minusDays(7))) {
            bucket = null;   // ADR-0089: the invoice was emailed this week and says the same
        }
        if (bucket != null && companyId.isPresent()) {
            String kind = switch (stage) {
                case GRACE -> SubscriptionNoticePayload.OVERDUE;
                case READ_ONLY -> SubscriptionNoticePayload.READ_ONLY;
                case SUSPENDED -> SubscriptionNoticePayload.SUSPENDED;
                default -> SubscriptionNoticePayload.DUE;
            };
            String key = "subscription:" + orgId + ":" + bucket + ":" + due;
            if (events.existsInCompanyWithPayloadValue(companyId.get(),
                    DomainEventType.AGG_SUBSCRIPTION, sub.getId(),
                    DomainEventType.SUBSCRIPTION_NOTICE, "noticeKey", key)) {
                return lines;   // already sent for this due date
            }
            SubscriptionInvoice inv = open.orElse(null);
            SubscriptionNoticePayload payload = new SubscriptionNoticePayload(key, kind,
                    e.plan().displayName(), due, e.readOnlyFrom(), e.suspendedFrom(),
                    inv == null ? null : inv.getInvoiceNo(),
                    inv == null ? null : inv.getCurrencyCode() + " "
                            + String.format(Locale.ROOT, "%,.2f", inv.getTotal()));
            outbox.publish(DomainEventType.SUBSCRIPTION_NOTICE, DomainEventType.AGG_SUBSCRIPTION,
                    sub.getId(), sub.getUid(), companyId.get(), null, payload);
            lines.add("org " + orgId + " notice " + bucket);
        }
        return lines;
    }

    /** Which reminder applies: 7, 3 and 1 days before the due date, then one per stage. */
    static String noticeBucket(SubscriptionStage stage, int daysToDue) {
        return switch (stage) {
            case TRIAL, ACTIVE -> {
                if (daysToDue < 0 || daysToDue > 7) {
                    yield null;
                }
                yield daysToDue >= 4 ? "due-7" : daysToDue >= 2 ? "due-3" : "due-1";
            }
            case GRACE -> "overdue";
            case READ_ONLY -> "read-only";
            case SUSPENDED -> "suspended";
            default -> null;
        };
    }

    private void publishOperatorSummary(LocalDate asOf) {
        Organisation platform = platformRegistry.platformOrganisationId()
                .map(this::organisationOf).orElse(null);
        if (platform == null) {
            return;
        }
        Optional<Long> companyId = subscriptions.primaryCompanyId(platform.getId());
        if (companyId.isEmpty()) {
            return;
        }
        List<DueTenantDto> due = computeDueList(7);
        if (due.isEmpty()) {
            return;
        }
        List<String> lines = due.stream().map(SubscriptionBillingServiceImpl::summaryLine).toList();
        LocalDate day = asOf != null ? asOf
                : LocalDate.now(gate.zoneOf(platform.getId()));
        outbox.publish(DomainEventType.SUBSCRIPTION_OPERATOR_SUMMARY,
                DomainEventType.AGG_SUBSCRIPTION, platform.getId(), platform.getUid(),
                companyId.get(), null,
                new SubscriptionOperatorSummaryPayload(day, lines));
    }

    private static String summaryLine(DueTenantDto d) {
        StringBuilder b = new StringBuilder();
        b.append(d.organisationName()).append(" - ").append(d.planName()).append(", ")
                .append(d.stage().toLowerCase(Locale.ROOT).replace('_', ' '))
                .append(", due ").append(d.dueDate());
        if (d.openInvoiceNo() != null) {
            b.append(", invoice ").append(d.openInvoiceNo()).append(' ')
                    .append(d.openInvoiceCurrency()).append(' ')
                    .append(d.openInvoiceTotal().toPlainString());
        }
        if (d.problem() != null) {
            b.append(" - ").append(d.problem());
        }
        return b.toString();
    }

    // =========================================================================
    // The tenant's own administrators
    // =========================================================================

    @Override
    public MySubscriptionDto mySubscription() {
        Organisation org = callerTenant();
        Optional<OrganisationSubscription> found = subscriptions.findByOrganisationId(org.getId());
        PlanCatalogueDto catalogue = PlanCatalogueDto.current();
        if (found.isEmpty()) {
            return new MySubscriptionDto(null, null, SubscriptionStage.UNRESTRICTED.name(), null,
                    null, null, null, null, null, false, false, false, List.of(),
                    Arrays.stream(PlanModule.values()).map(PlanCatalogueDto.ModuleDto::of).toList(),
                    List.of(), history.invoicesOf(org, false), history.paymentsOf(org, false), false,
                    catalogue, null, paymentMethods.active(), smsBundles.active());
        }
        OrganisationSubscription sub = found.get();
        Entitlement e = Entitlement.of(sub, gate.zoneOf(org.getId()));
        List<TenantSubscriptionDto.CapUsage> caps = Arrays.stream(CapResource.values())
                .map(c -> new TenantSubscriptionDto.CapUsage(c.name(), e.plan().cap(c),
                        e.override(c), e.cap(c), Math.toIntExact(gate.inUse(org.getId(), c))))
                .toList();
        List<PlanCatalogueDto.ModuleDto> modules = Arrays.stream(PlanModule.values())
                .filter(e::includes).map(PlanCatalogueDto.ModuleDto::of).toList();
        return new MySubscriptionDto(e.plan().name(), e.plan().displayName(),
                e.stageOn(LocalDate.now(e.zone())).name(), sub.getBillingCycle().name(),
                sub.getTrialEndsOn(), sub.getPaidUntil(), e.dueDate(), e.readOnlyFrom(),
                e.suspendedFrom(), e.restaurant(), e.orbixHq(), e.has(AddOn.MOBILE_POS), caps,
                modules, SubscriptionServiceImpl.lockedModules(e),
                history.invoicesOf(org, false), history.paymentsOf(org, false),
                upgradeRequests.existsByOrganisationIdAndStatus(org.getId(),
                        UpgradeRequestStatus.OPEN), catalogue, sub.getBillingEmail(),
                paymentMethods.active(), smsBundles.active());
    }

    @Override
    public SubscriptionInvoiceDto myInvoice(String invoiceUid) {
        Organisation org = callerTenant();
        return history.toDto(requireOwnInvoice(org, invoiceUid), org);
    }

    @Override
    public SubscriptionInvoicePrintDto myInvoicePrint(String invoiceUid) {
        Organisation org = callerTenant();
        return emails.print(requireOwnInvoice(org, invoiceUid), org);
    }

    private SubscriptionInvoice requireOwnInvoice(Organisation org, String invoiceUid) {
        return invoices.findByUid(invoiceUid)
                .filter(i -> i.getOrganisationId().equals(org.getId()))
                .filter(i -> i.getStatus() != InvoiceStatus.VOID)
                .orElseThrow(() -> new NotFoundException("Invoice not found."));
    }

    @Override
    @Transactional
    public void setMyBillingEmail(BillingEmailRequest request) {
        changeBillingEmail(callerTenant(), request);
    }

    @Override
    @Transactional
    public void requestUpgrade(CreateUpgradeRequest request) {
        Organisation org = callerTenant();
        String module = blankToNull(request.moduleCode());
        if (module != null) {
            try {
                module = PlanModule.valueOf(module.toUpperCase(Locale.ROOT)).name();
            } catch (IllegalArgumentException unknown) {
                throw new IllegalArgumentException("Unknown module.");
            }
        }
        if (upgradeRequests.existsByOrganisationIdAndStatus(org.getId(),
                UpgradeRequestStatus.OPEN)) {
            throw new ConflictException(
                    "Your organisation already has an upgrade request open. Your provider will "
                            + "contact you.");
        }
        SubscriptionUpgradeRequest saved = upgradeRequests.save(new SubscriptionUpgradeRequest(
                org.getId(), module, blankToNull(request.note()), actorId()));
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("requestUid", saved.getUid());
        detail.put("module", String.valueOf(module));
        audit.record(AuditEvent.of(AuditActions.ORG_SUBSCRIPTION_UPGRADE_REQUEST, "organisations",
                org.getId(), org.getUid()).detail(detail));
    }

    // =========================================================================

    /** NOT FOUND rather than FORBIDDEN for a non-root caller: no existence oracle. */
    private static void requireOperator() {
        RequestContext.Principal caller = RequestContext.get();
        if (caller == null || !caller.root()) {
            throw new NotFoundException("Not found.");
        }
    }

    private Organisation requireTenant(String organisationUid) {
        requireOperator();
        Organisation org = organisations.findByUid(organisationUid)
                .orElseThrow(() -> new NotFoundException("Organisation not found."));
        if (platformRegistry.isPlatform(org.getId())) {
            throw new ConflictException("The platform organisation has no subscription.");
        }
        return org;
    }

    /** The caller's own organisation, never one named in the request. */
    private Organisation callerTenant() {
        RequestContext.Principal caller = RequestContext.get();
        if (caller == null || caller.organisationId() == null
                || platformRegistry.isPlatform(caller.organisationId())) {
            throw new NotFoundException("Not found.");
        }
        return organisations.findScopedById(caller.organisationId())
                .orElseThrow(() -> new NotFoundException("Not found."));
    }

    /** The organisation an operator-loaded row belongs to (its id comes from that row). */
    private Organisation organisationOf(Long organisationId) {
        return organisations.findAllById(List.of(organisationId)).stream().findFirst()
                .orElse(null);
    }

    private Map<Long, Organisation> organisationsOf(List<OrganisationSubscription> subs) {
        return organisations.findAllById(subs.stream()
                        .map(OrganisationSubscription::getOrganisationId).distinct().toList())
                .stream().collect(Collectors.toMap(Organisation::getId, Function.identity()));
    }

    private Map<Long, SubscriptionInvoice> openInvoicesByOrg() {
        return invoices.findByStatus(InvoiceStatus.OPEN).stream()
                .filter(SubscriptionInvoice::isSubscription)
                .collect(Collectors.toMap(SubscriptionInvoice::getOrganisationId,
                        Function.identity(), (a, b) -> a));
    }

    private static List<SubscriptionOverviewDto.Money> money(Map<String, BigDecimal> byCurrency) {
        return byCurrency.entrySet().stream()
                .map(en -> new SubscriptionOverviewDto.Money(en.getKey(), en.getValue()))
                .toList();
    }

    private static SubscriptionPriceDto toDto(SubscriptionPrice p) {
        BillableItem item = p.getItem();
        return new SubscriptionPriceDto(item.name(), item.displayName(),
                p.getBillingCycle().name(), p.getCurrencyCode(), p.getAmount(),
                p.getUpdatedAt() != null ? p.getUpdatedAt() : p.getCreatedAt());
    }

    private UpgradeRequestDto toDto(SubscriptionUpgradeRequest r, Organisation org) {
        String moduleName = null;
        if (r.getModuleCode() != null) {
            try {
                moduleName = PlanModule.valueOf(r.getModuleCode()).displayName();
            } catch (IllegalArgumentException gone) {
                moduleName = r.getModuleCode();
            }
        }
        return new UpgradeRequestDto(r.getUid(), org == null ? null : org.getUid(),
                org == null ? null : org.getName(), r.getModuleCode(), moduleName, r.getNote(),
                r.getStatus().name(), subscriptions.usernameOf(r.getRequestedBy()).orElse(null),
                r.getCreatedAt(),
                r.getHandledBy() == null ? null
                        : subscriptions.usernameOf(r.getHandledBy()).orElse(null),
                r.getHandledAt(), r.getHandledNote());
    }

    private static Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p == null ? null : p.userId();
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
