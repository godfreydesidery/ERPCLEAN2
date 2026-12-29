package com.erp.modules.subscription.service;

import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.subscription.domain.dto.IssueOneOffInvoiceRequest;
import com.erp.modules.subscription.domain.dto.IssueSmsInvoiceRequest;
import com.erp.modules.subscription.domain.dto.RecordSubscriptionPaymentRequest;
import com.erp.modules.subscription.domain.dto.SmsCreditPayload;
import com.erp.modules.subscription.domain.entity.SmsBundle;
import com.erp.modules.subscription.domain.entity.SubscriptionInvoice;
import com.erp.modules.subscription.domain.entity.SubscriptionPayment;
import com.erp.modules.subscription.domain.enums.InvoiceStatus;
import com.erp.modules.subscription.repository.OrganisationSubscriptionRepository;
import com.erp.modules.subscription.repository.SmsBundleRepository;
import com.erp.modules.subscription.repository.SubscriptionInvoiceRepository;
import com.erp.modules.subscription.repository.SubscriptionPaymentRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Invoices with the operator's own lines (ADR-0089): setup, training, devices, and invoices for
 * SMS bundles (ADR-0090), which are paid in full and then add their messages. They take part
 * payments, never move the subscription's paid-until date and never limit access. Every change to
 * the balance locks the invoice row first, so two payments at once cannot pay more than the total.
 */
@Component
public class OneOffInvoicing {

    private final SubscriptionInvoiceRepository invoices;
    private final SubscriptionPaymentRepository payments;
    private final SubscriptionInvoicing invoicing;
    private final SubscriptionHistory history;
    private final SubscriptionBillingEmails emails;
    private final SubscriptionGate gate;
    private final AuditService audit;
    private final SmsBundleRepository bundles;
    private final OrganisationSubscriptionRepository subscriptions;
    private final OutboxPublisher outbox;

    public OneOffInvoicing(SubscriptionInvoiceRepository invoices,
                           SubscriptionPaymentRepository payments, SubscriptionInvoicing invoicing,
                           SubscriptionHistory history, SubscriptionBillingEmails emails,
                           SubscriptionGate gate, AuditService audit, SmsBundleRepository bundles,
                           OrganisationSubscriptionRepository subscriptions,
                           OutboxPublisher outbox) {
        this.invoices = invoices;
        this.payments = payments;
        this.invoicing = invoicing;
        this.history = history;
        this.emails = emails;
        this.gate = gate;
        this.audit = audit;
        this.bundles = bundles;
        this.subscriptions = subscriptions;
        this.outbox = outbox;
    }

    @Transactional
    public SubscriptionInvoice issue(Organisation org, IssueOneOffInvoiceRequest request,
                                     Long actorId) {
        List<SubscriptionInvoice.Charge> charges = request.lines().stream()
                .map(l -> SubscriptionInvoice.Charge.of(l.item(), l.description().trim(),
                        l.quantity(), l.unitPrice()))
                .toList();
        if (charges.stream().allMatch(c -> c.amount().signum() == 0)) {
            throw new IllegalArgumentException("The invoice total must be more than 0.");
        }
        return save(org, request.dueOn(), request.currencyCode().toUpperCase(Locale.ROOT), charges,
                null, actorId);
    }

    /** One bundle at today's price. The invoice keeps the size and price it was sold with. */
    @Transactional
    public SubscriptionInvoice issueSms(Organisation org, IssueSmsInvoiceRequest request,
                                        Long actorId) {
        SmsBundle bundle = bundles.findByUid(request.bundleUid().trim())
                .orElseThrow(() -> new NotFoundException("SMS bundle not found."));
        if (!bundle.isActive()) {
            throw new ConflictException("This bundle is no longer sold. Choose another one.");
        }
        String text = bundle.getName() + " ("
                + String.format(Locale.ENGLISH, "%,d", bundle.getMessages()) + " SMS messages)";
        return save(org, request.dueOn(), bundle.getCurrencyCode(),
                List.of(new SubscriptionInvoice.Charge("SMS", text, BigDecimal.ONE,
                        bundle.getPrice(), bundle.getPrice())), bundle.getMessages(), actorId);
    }

    private SubscriptionInvoice save(Organisation org, LocalDate dueOn, String currency,
                                     List<SubscriptionInvoice.Charge> charges, Integer smsMessages,
                                     Long actorId) {
        LocalDate today = LocalDate.now(gate.zoneOf(org.getId()));
        if (dueOn.isBefore(today)) {
            throw new IllegalArgumentException("The due date cannot be in the past.");
        }
        SubscriptionInvoice invoice = invoicing.saveOneOff(org.getId(), today, dueOn, currency,
                charges, smsMessages, actorId);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("invoiceNo", invoice.getInvoiceNo());
        detail.put("kind", invoice.getKind().name());
        detail.put("total", invoice.getTotal().toPlainString());
        detail.put("currency", invoice.getCurrencyCode());
        record(AuditActions.ORG_SUBSCRIPTION_INVOICE_ISSUE, org, detail);
        emails.invoice(invoice, org, null);
        return invoice;
    }

    /** @param invoice a one-off invoice of {@code org}, loaded with its row locked */
    @Transactional
    public void pay(Organisation org, SubscriptionInvoice invoice,
                    RecordSubscriptionPaymentRequest r, Long actorId) {
        requireOpen(invoice);
        String currency = r.currencyCode().toUpperCase(Locale.ROOT);
        if (!invoice.getCurrencyCode().equals(currency)) {
            throw new IllegalArgumentException("Invoice " + invoice.getInvoiceNo() + " is in "
                    + invoice.getCurrencyCode() + ".");
        }
        if (r.amount().signum() <= 0) {
            throw new IllegalArgumentException("Enter an amount of more than 0.");
        }
        BigDecimal balance = invoice.getTotal().subtract(history.paidOn(invoice));
        if (r.amount().compareTo(balance) > 0) {
            throw new IllegalArgumentException("The balance of invoice " + invoice.getInvoiceNo()
                    + " is " + currency + " " + String.format(Locale.ROOT, "%,.2f", balance)
                    + ". The payment cannot be more than that.");
        }
        if (invoice.getSmsMessages() != null && r.amount().compareTo(balance) < 0) {
            throw new IllegalArgumentException("An SMS invoice must be paid in full: " + currency
                    + " " + String.format(Locale.ROOT, "%,.2f", balance) + ".");
        }
        SubscriptionPayment payment = payments.saveAndFlush(new SubscriptionPayment(org.getId(),
                r.amount(), currency, r.paidOn(), null, trimmed(r.reference()), trimmed(r.note()),
                actorId, invoice.getId()));
        BigDecimal left = balance.subtract(r.amount());
        if (left.signum() == 0) {
            invoice.markPaid(r.paidOn(), actorId);
            invoices.save(invoice);
            changeSmsBalance(payment, invoice, 1, actorId);
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("paymentUid", payment.getUid());
        detail.put("invoiceNo", invoice.getInvoiceNo());
        detail.put("amount", payment.getAmount().toPlainString());
        detail.put("currency", currency);
        detail.put("paidOn", payment.getPaidOn().toString());
        detail.put("balance", left.toPlainString());
        record(AuditActions.ORG_SUBSCRIPTION_PAYMENT, org, detail);
        emails.payment(payment, invoice, org, null);
    }

    /** A payment recorded by mistake or refunded: it no longer counts, and the balance goes up. */
    @Transactional
    public void cancelPayment(Organisation org, String paymentUid, String reason, Long actorId) {
        SubscriptionPayment payment = payments.findByUid(paymentUid)
                .filter(p -> p.getOrganisationId().equals(org.getId()))
                .orElseThrow(() -> new NotFoundException("Payment not found."));
        if (payment.getPaidUntil() != null) {
            throw new ConflictException("Only a payment on a one-off or SMS invoice can be cancelled. "
                    + "To correct a subscription payment, record a new one.");
        }
        lock(payment.getInvoiceId());
        // Checked by the update itself: a second cancel at the same moment changes no row.
        String why = reason.trim();
        if (payments.cancel(payment.getId(), org.getId(), actorId, why) == 0) {
            throw new ConflictException("This payment is already cancelled.");
        }
        SubscriptionInvoice invoice = lock(payment.getInvoiceId());   // the update cleared it
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            invoice.reopen(actorId);
            invoices.save(invoice);
            changeSmsBalance(payment, invoice, -1, actorId);
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("paymentUid", payment.getUid());
        detail.put("invoiceNo", invoice.getInvoiceNo());
        detail.put("amount", payment.getAmount().toPlainString());
        detail.put("currency", payment.getCurrencyCode());
        detail.put("reason", why);
        record(AuditActions.ORG_SUBSCRIPTION_PAYMENT_CANCEL, org, detail);
    }

    /** The notifications module keeps the balance, so it is told through the outbox. */
    private void changeSmsBalance(SubscriptionPayment payment, SubscriptionInvoice invoice,
                                  int sign, Long actorId) {
        if (invoice.getSmsMessages() == null) {
            return;
        }
        Long companyId = subscriptions.primaryCompanyId(payment.getOrganisationId())
                .orElseThrow(() -> new ConflictException(
                        "This tenant has no active company, so its SMS balance cannot be changed."));
        outbox.publish(DomainEventType.SUBSCRIPTION_SMS_CREDIT, DomainEventType.AGG_SUBSCRIPTION,
                payment.getId(), payment.getUid(), companyId, null, new SmsCreditPayload(
                        payment.getOrganisationId(), payment.getId(),
                        sign * invoice.getSmsMessages(), actorId));
    }

    private SubscriptionInvoice lock(Long invoiceId) {
        return invoices.lockById(invoiceId)
                .orElseThrow(() -> new NotFoundException("Invoice not found."));
    }

    /** Voiding would hide money received, so the payments are cancelled first. */
    void requireNoPayments(SubscriptionInvoice invoice) {
        if (!invoice.isSubscription() && history.paidOn(invoice).signum() > 0) {
            throw new ConflictException("Invoice " + invoice.getInvoiceNo()
                    + " has payments. Cancel them before voiding it.");
        }
    }

    /**
     * Which reminder applies today: up to 3 days before the due date, the day after it, then after
     * 7, 14 and 30 days. Each is sent once, also when a night was missed. After that the operator's
     * list of unpaid invoices takes over. Null = none.
     */
    static String reminder(SubscriptionInvoice invoice, LocalDate today) {
        long late = ChronoUnit.DAYS.between(invoice.getDueOn(), today);
        if (late < -3 || (late <= 0
                && !invoice.getIssuedOn().isBefore(invoice.getDueOn().minusDays(3)))) {
            return null;   // too early, or the invoice itself was emailed in these days
        }
        return late <= 0 ? "due" : late < 7 ? "overdue-1" : late < 14 ? "overdue-7"
                : late < 30 ? "overdue-14" : "overdue-30";
    }

    static void requireOpen(SubscriptionInvoice invoice) {
        if (!invoice.isOpen()) {
            throw new ConflictException("Invoice " + invoice.getInvoiceNo() + " is "
                    + invoice.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
    }

    private void record(String action, Organisation org, Map<String, Object> detail) {
        audit.record(AuditEvent.of(action, "organisations", org.getId(), org.getUid())
                .detail(detail));
    }

    private static String trimmed(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
