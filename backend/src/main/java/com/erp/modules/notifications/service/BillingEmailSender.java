package com.erp.modules.notifications.service;

import com.erp.modules.documents.service.SubscriptionInvoicePdf;
import com.erp.modules.notifications.domain.entity.SubscriptionBillingEmail;
import com.erp.modules.notifications.repository.SubscriptionBillingEmailRepository;
import com.erp.modules.notifications.service.channel.ChannelAdapter.Attachment;
import com.erp.modules.notifications.service.channel.ChannelAdapter.OutboundMessage;
import com.erp.modules.notifications.service.channel.SendFailure;
import com.erp.modules.subscription.domain.dto.PaymentMethodDto;
import com.erp.modules.subscription.domain.dto.SubscriptionBillingEmailPayload;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Writes and sends one invoice or payment email, and records the outcome (ADR-0089). */
@Component
public class BillingEmailSender {

    private static final Logger log = LoggerFactory.getLogger(BillingEmailSender.class);
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final SubscriptionBillingEmailRepository emails;
    private final SubscriptionInvoicePdf pdf;
    private final PlatformMailer mailer;

    public BillingEmailSender(SubscriptionBillingEmailRepository emails,
                              SubscriptionInvoicePdf pdf, PlatformMailer mailer) {
        this.emails = emails;
        this.pdf = pdf;
        this.mailer = mailer;
    }

    /** No transaction is open while the mail server is contacted. */
    public void send(Long emailId, SubscriptionBillingEmailPayload payload) {
        SubscriptionBillingEmail email = emails
                .findByIdAndOrganisationId(emailId, payload.organisationId())
                .filter(e -> SubscriptionBillingEmail.PENDING.equals(e.getStatus()))
                .orElse(null);
        if (email == null) {
            return;
        }
        Attachment attachment = null;
        try {
            if (payload.print() != null) {
                attachment = new Attachment(payload.print().invoice().invoiceNo() + ".pdf",
                        "application/pdf", pdf.render(payload.print()));
            }
        } catch (RuntimeException e) {
            log.error("Billing email id={}: the PDF could not be made", emailId, e);
            email.failed("The invoice PDF could not be made.");
            emails.save(email);
            return;
        }
        try {
            mailer.sendOne(new OutboundMessage(email.getSentTo(), subject(payload), body(payload),
                    payload.sellerName(), null, attachment));
            email.sent();
        } catch (SendFailure failure) {
            if (failure.certainlyNotSent()) {
                email.failed(failure.getMessage());
            } else {
                email.unclear(failure.getMessage());
            }
        }
        emails.save(email);
    }

    static String subject(SubscriptionBillingEmailPayload p) {
        if (SubscriptionBillingEmailPayload.PAYMENT.equals(p.kind())) {
            return "Payment received: " + money(p.payment().currencyCode(), p.payment().amount());
        }
        return "Invoice " + p.print().invoice().invoiceNo()
                + (p.sellerName() == null ? "" : " from " + p.sellerName());
    }

    static String body(SubscriptionBillingEmailPayload p) {
        return (SubscriptionBillingEmailPayload.PAYMENT.equals(p.kind()) ? paymentBody(p)
                : invoiceBody(p))
                + "\n\nYou can also see your invoices and payments in the system, under "
                + "My subscription.";
    }

    private static String invoiceBody(SubscriptionBillingEmailPayload p) {
        SubscriptionInvoiceDto inv = p.print().invoice();
        String text = "Invoice " + inv.invoiceNo() + " for the " + inv.planName() + " plan, "
                + day(inv.periodStart()) + " to " + day(inv.periodEnd()) + ", is attached.";
        if (inv.paidOn() != null) {
            return text + "\n\nIt was paid on " + day(inv.paidOn()) + ".";
        }
        text += "\n\nAmount to pay: " + money(inv.currencyCode(), inv.total())
                + "\nDue date: " + day(inv.dueOn());
        List<PaymentMethodDto> methods = p.print().paymentMethods();
        if (methods.isEmpty()) {
            return text;
        }
        return text + "\n\nHow to pay\n- "
                + String.join("\n- ", methods.stream().map(PaymentMethodDto::oneLine).toList())
                + "\n\nPlease use the invoice number, " + inv.invoiceNo()
                + ", as the payment reference.";
    }

    private static String paymentBody(SubscriptionBillingEmailPayload p) {
        SubscriptionBillingEmailPayload.Payment pay = p.payment();
        String text = "Thank you. We received your payment of "
                + money(pay.currencyCode(), pay.amount()) + " on " + day(pay.paidOn()) + "."
                + "\n\nYour subscription is paid until " + day(pay.paidUntil()) + ".";
        if (pay.reference() != null) {
            text += "\nPayment reference: " + pay.reference();
        }
        if (p.print() != null) {
            text += "\nInvoice " + p.print().invoice().invoiceNo()
                    + " is now paid. A copy is attached.";
        }
        return text;
    }

    private static String money(String currency, BigDecimal amount) {
        return currency + " " + String.format(Locale.ROOT, "%,.2f", amount);
    }

    private static String day(LocalDate d) {
        return d == null ? "-" : d.format(DAY);
    }
}
