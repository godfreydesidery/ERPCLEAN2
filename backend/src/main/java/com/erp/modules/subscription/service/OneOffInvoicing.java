package com.erp.modules.subscription.service;

import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.subscription.domain.dto.IssueOneOffInvoiceRequest;
import com.erp.modules.subscription.domain.dto.RecordSubscriptionPaymentRequest;
import com.erp.modules.subscription.domain.entity.SubscriptionInvoice;
import com.erp.modules.subscription.domain.entity.SubscriptionPayment;
import com.erp.modules.subscription.domain.enums.InvoiceStatus;
import com.erp.modules.subscription.repository.SubscriptionInvoiceRepository;
import com.erp.modules.subscription.repository.SubscriptionPaymentRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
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
 * Invoices with the operator's own lines (ADR-0089): setup, training, devices. They take part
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

    public OneOffInvoicing(SubscriptionInvoiceRepository invoices,
                           SubscriptionPaymentRepository payments, SubscriptionInvoicing invoicing,
                           SubscriptionHistory history, SubscriptionBillingEmails emails,
                           SubscriptionGate gate, AuditService audit) {
        this.invoices = invoices;
        this.payments = payments;
        this.invoicing = invoicing;
        this.history = history;
        this.emails = emails;
        this.gate = gate;
        this.audit = audit;
    }

    @Transactional
    public SubscriptionInvoice issue(Organisation org, IssueOneOffInvoiceRequest request,
                                     Long actorId) {
        LocalDate today = LocalDate.now(gate.zoneOf(org.getId()));
        if (request.dueOn().isBefore(today)) {
            throw new IllegalArgumentException("The due date cannot be in the past.");
        }
        List<SubscriptionInvoice.Charge> charges = request.lines().stream()
                .map(l -> SubscriptionInvoice.Charge.of(l.item(), l.description().trim(),
                        l.quantity(), l.unitPrice()))
                .toList();
        if (charges.stream().allMatch(c -> c.amount().signum() == 0)) {
            throw new IllegalArgumentException("The invoice total must be more than 0.");
        }
        SubscriptionInvoice invoice = invoicing.saveOneOff(org.getId(), today, request.dueOn(),
                request.currencyCode().toUpperCase(Locale.ROOT), charges, actorId);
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
        SubscriptionPayment payment = payments.saveAndFlush(new SubscriptionPayment(org.getId(),
                r.amount(), currency, r.paidOn(), null, trimmed(r.reference()), trimmed(r.note()),
                actorId, invoice.getId()));
        BigDecimal left = balance.subtract(r.amount());
        if (left.signum() == 0) {
            invoice.markPaid(r.paidOn(), actorId);
            invoices.save(invoice);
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
            throw new ConflictException("Only a payment on a one-off invoice can be cancelled. To "
                    + "correct a subscription payment, record a new one.");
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
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("paymentUid", payment.getUid());
        detail.put("invoiceNo", invoice.getInvoiceNo());
        detail.put("amount", payment.getAmount().toPlainString());
        detail.put("currency", payment.getCurrencyCode());
        detail.put("reason", why);
        record(AuditActions.ORG_SUBSCRIPTION_PAYMENT_CANCEL, org, detail);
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
