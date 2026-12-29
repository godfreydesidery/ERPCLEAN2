package com.erp.modules.subscription.service;

import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto;
import com.erp.modules.subscription.domain.entity.OrganisationSubscription;
import com.erp.modules.subscription.domain.entity.SubscriptionInvoice;
import com.erp.modules.subscription.domain.entity.SubscriptionPrice;
import com.erp.modules.subscription.domain.enums.AddOn;
import com.erp.modules.subscription.domain.enums.BillableItem;
import com.erp.modules.subscription.domain.enums.BillingCycle;
import com.erp.modules.subscription.domain.enums.InvoiceStatus;
import com.erp.modules.subscription.domain.enums.SubscriptionStage;
import com.erp.modules.subscription.repository.OrganisationSubscriptionRepository;
import com.erp.modules.subscription.repository.SubscriptionInvoiceRepository;
import com.erp.modules.subscription.repository.SubscriptionPriceRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.security.PlatformOrganisationRegistry;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * How a subscription invoice is made (ADR-0075 D-2), shared by the operator's "Issue now", the
 * nightly run and the plan-change path, so all three follow the same rules:
 *
 * <ul>
 *   <li><b>Period.</b> Starts the day after the due date (paid-until, or the trial end), so paying
 *       carries on from where the last period stopped. A SUSPENDED tenant - or one that never lapses -
 *       restarts from today: nobody pays for days they could not use. Ends after one billing cycle,
 *       or on the operator's explicit date (required for a custom cycle).
 *   <li><b>Due.</b> On the current due date (pay before it lapses); today when restarting.
 *   <li><b>Charges.</b> The tenant's contract price, as one line, if set; else the price list - the
 *       plan, then each add-on held. A missing price is refused, never guessed.
 *   <li><b>VAT.</b> {@code erp.subscriptions.vat-rate} percent on top (prices exclude VAT).
 *   <li><b>One open invoice per tenant</b> (a database rule), and never two live invoices for the
 *       same period start.
 * </ul>
 */
@Component
public class SubscriptionInvoicing {

    private final SubscriptionInvoiceRepository invoices;
    private final SubscriptionPriceRepository prices;
    private final OrganisationSubscriptionRepository subscriptions;
    private final OrganisationRepository organisations;
    private final PlatformOrganisationRegistry platformRegistry;
    private final SubscriptionGate gate;
    private final AuditService audit;
    private final BigDecimal vatRate;
    private final SubscriptionBillingEmails emails;

    public SubscriptionInvoicing(SubscriptionInvoiceRepository invoices,
                                 SubscriptionPriceRepository prices,
                                 OrganisationSubscriptionRepository subscriptions,
                                 OrganisationRepository organisations,
                                 PlatformOrganisationRegistry platformRegistry,
                                 SubscriptionGate gate, AuditService audit,
                                 SubscriptionBillingEmails emails,
                                 @Value("${erp.subscriptions.vat-rate:18.00}") BigDecimal vatRate) {
        this.invoices = invoices;
        this.prices = prices;
        this.subscriptions = subscriptions;
        this.organisations = organisations;
        this.platformRegistry = platformRegistry;
        this.gate = gate;
        this.audit = audit;
        this.vatRate = vatRate;
        this.emails = emails;
    }

    /** What the next invoice would charge, or why it cannot be issued. */
    record Quote(String currency, List<SubscriptionInvoice.Charge> charges, String problem) {
    }

    /**
     * Issue the next invoice for {@code sub}. {@code manual} = the operator asked: every reason not
     * to issue is a refusal they can act on. Otherwise (the nightly run) the same reasons answer
     * empty, quietly.
     */
    @Transactional
    public Optional<SubscriptionInvoice> issue(OrganisationSubscription sub, LocalDate today,
                                               LocalDate explicitEnd, boolean manual,
                                               Long actorId) {
        Long orgId = sub.getOrganisationId();
        Optional<SubscriptionInvoice> open =
                invoices.findFirstByOrganisationIdAndStatus(orgId, InvoiceStatus.OPEN);
        if (open.isPresent()) {
            return refuse(manual, "Invoice " + open.get().getInvoiceNo()
                    + " is still open. Void it before issuing another.");
        }
        Entitlement e = Entitlement.of(sub, gate.zoneOf(orgId));
        SubscriptionStage stage = e.stageOn(today);
        LocalDate due = e.dueDate();
        boolean restart = due == null || stage == SubscriptionStage.SUSPENDED;
        LocalDate start = restart ? today : due.plusDays(1);
        LocalDate dueOn = restart ? today : due;

        BillingCycle cycle = sub.getBillingCycle();
        LocalDate end;
        if (explicitEnd != null) {
            end = explicitEnd;
        } else if (cycle.listed()) {
            end = start.plusMonths(cycle.months()).minusDays(1);
        } else {
            return refuse(manual, "A custom billing cycle needs the period's end date.");
        }
        if (end.isBefore(start)) {
            return refuse(manual, "The period would end (" + end + ") before it starts (" + start
                    + ").");
        }
        if (invoices.existsByOrganisationIdAndPeriodStartAndStatusIn(orgId, start,
                List.of(InvoiceStatus.OPEN, InvoiceStatus.PAID))) {
            return refuse(manual, "The period starting " + start + " is already invoiced.");
        }
        Quote quote = quote(sub);
        if (quote.problem() != null) {
            return refuse(manual, quote.problem());
        }

        String number = String.format(Locale.ROOT, "SUB-%06d", invoices.nextNumber());
        SubscriptionInvoice invoice = invoices.save(SubscriptionInvoice.issue(number, orgId,
                sub.getPlanCode(), cycle, start, end, today, dueOn, quote.currency(),
                quote.charges(), vatRate, seller(), buyer(orgId), actorId));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("invoiceNo", invoice.getInvoiceNo());
        detail.put("periodStart", start.toString());
        detail.put("periodEnd", end.toString());
        detail.put("total", invoice.getTotal().toPlainString());
        detail.put("currency", invoice.getCurrencyCode());
        detail.put("by", manual ? "operator" : "nightly run");
        Optional<Organisation> org = organisations.findScopedById(orgId);
        org.ifPresent(o -> audit.record(
                AuditEvent.of(AuditActions.ORG_SUBSCRIPTION_INVOICE_ISSUE, "organisations",
                        o.getId(), o.getUid()).detail(detail)));
        emails.invoice(invoice, org.orElse(null), null);
        return Optional.of(invoice);
    }

    /** Void the tenant's open invoice, if any (a plan or price change makes it wrong). */
    @Transactional
    public Optional<SubscriptionInvoice> voidOpen(Long organisationId, String reason,
                                                  Long actorId) {
        Optional<SubscriptionInvoice> open =
                invoices.findFirstByOrganisationIdAndStatus(organisationId, InvoiceStatus.OPEN);
        open.ifPresent(inv -> {
            inv.voidIt(reason, actorId);
            invoices.save(inv);
            recordVoid(inv, reason);
        });
        return open;
    }

    void recordVoid(SubscriptionInvoice inv, String reason) {
        organisations.findScopedById(inv.getOrganisationId()).ifPresent(o -> audit.record(
                AuditEvent.of(AuditActions.ORG_SUBSCRIPTION_INVOICE_VOID, "organisations",
                        o.getId(), o.getUid()).detail(Map.of("invoiceNo", inv.getInvoiceNo(),
                        "reason", reason))));
    }

    /** The charges of the next invoice, or why there are none. */
    Quote quote(OrganisationSubscription sub) {
        BillableItem planItem = BillableItem.of(sub.getPlanCode());
        if (sub.getContractAmount() != null) {
            String label = sub.getPlanCode().displayName() + " plan - contract price";
            return new Quote(sub.getContractCurrency(), List.of(
                    new SubscriptionInvoice.Charge(planItem, label, sub.getContractAmount())),
                    null);
        }
        BillingCycle cycle = sub.getBillingCycle();
        if (!cycle.listed()) {
            return new Quote(null, List.of(),
                    "A custom billing cycle has no list price. Set a contract price.");
        }
        List<BillableItem> items = new ArrayList<>();
        items.add(planItem);
        if (sub.isAddOnRestaurant()) {
            items.add(BillableItem.of(AddOn.RESTAURANT));
        }
        if (sub.isAddOnOrbixHq()) {
            items.add(BillableItem.of(AddOn.ORBIXHQ));
            if (sub.isAddOnMobilePos()) {
                items.add(BillableItem.of(AddOn.MOBILE_POS));
            }
        }
        List<SubscriptionInvoice.Charge> charges = new ArrayList<>();
        String currency = null;
        for (BillableItem item : items) {
            Optional<SubscriptionPrice> price = prices.findByItemAndBillingCycle(item, cycle);
            if (price.isEmpty()) {
                return new Quote(null, List.of(), "No " + cycleLabel(cycle).toLowerCase(Locale.ROOT)
                        + " price is set for the " + item.displayName()
                        + ". Set it on the price list.");
            }
            if (currency != null && !currency.equals(price.get().getCurrencyCode())) {
                return new Quote(null, List.of(), "The prices for this tenant are in different "
                        + "currencies (" + currency + ", " + price.get().getCurrencyCode()
                        + "). Use one currency, or set a contract price.");
            }
            currency = price.get().getCurrencyCode();
            charges.add(new SubscriptionInvoice.Charge(item,
                    item.displayName() + " (" + cycleLabel(cycle) + ")", price.get().getAmount()));
        }
        return new Quote(currency, charges, null);
    }

    static String cycleLabel(BillingCycle cycle) {
        return switch (cycle) {
            case MONTHLY -> "Monthly";
            case QUARTERLY -> "Quarterly";
            case HALF_YEARLY -> "Half-yearly";
            case ANNUAL -> "Annual";
            case CUSTOM -> "Custom";
        };
    }

    /** The platform's own company: the invoice's seller. */
    private SubscriptionInvoice.Party seller() {
        return platformRegistry.platformOrganisationId()
                .flatMap(this::party)
                .orElse(null);
    }

    private SubscriptionInvoice.Party buyer(Long organisationId) {
        return party(organisationId).orElseGet(() -> organisations.findScopedById(organisationId)
                .map(o -> new SubscriptionInvoice.Party(o.getName(), null, null))
                .orElse(null));
    }

    private Optional<SubscriptionInvoice.Party> party(Long organisationId) {
        return subscriptions.primaryCompanyId(organisationId)
                .flatMap(subscriptions::partyOfCompany)
                .map(p -> new SubscriptionInvoice.Party(p.getName(), p.getTin(), p.getVrn()));
    }

    private static <T> Optional<T> refuse(boolean manual, String message) {
        if (manual) {
            throw new ConflictException(message);
        }
        return Optional.empty();
    }

    // -------------------------------------------------------------------------

    static SubscriptionInvoiceDto toDto(SubscriptionInvoice i, Organisation org) {
        return new SubscriptionInvoiceDto(i.getUid(), i.getInvoiceNo(),
                org == null ? null : org.getUid(), org == null ? null : org.getName(),
                i.getPlanCode().name(), i.getPlanCode().displayName(), i.getBillingCycle().name(),
                i.getPeriodStart(), i.getPeriodEnd(), i.getIssuedOn(), i.getDueOn(),
                i.getCurrencyCode(), i.getSubtotal(), i.getVatRate(), i.getVatAmount(),
                i.getTotal(), i.getStatus().name(), i.getPaidOn(), i.getVoidReason(),
                new SubscriptionInvoiceDto.Party(i.getSellerName(), i.getSellerTin(),
                        i.getSellerVrn()),
                new SubscriptionInvoiceDto.Party(i.getBuyerName(), i.getBuyerTin(),
                        i.getBuyerVrn()),
                i.getLines().stream().map(l -> new SubscriptionInvoiceDto.Line(l.getLineNo(),
                        l.getItem().name(), l.getDescription(), l.getAmount())).toList());
    }
}
