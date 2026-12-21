package com.erp.modules.notifications.events;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.notifications.service.AudienceResolver;
import com.erp.modules.subscription.domain.dto.SubscriptionNoticePayload;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventHandler;
import com.erp.platform.events.DomainEventType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code SUBSCRIPTION.NOTICE} → an email to the tenant's administrators (ADR-0075 D-5): 7, 3 and 1
 * days before the due date, when overdue, when read-only starts and on suspension.
 *
 * <p>Email only, by owner ruling (2026-12-10): no in-app notice, because that would need new
 * {@code notification_types} keys and V21 fixes the allowed keys with a CHECK. The tenant sees the
 * same state on its banner and its subscription page. Each notice is published once - the
 * subscription run checks the outbox for its key before publishing - so this handler only sends.
 * Recipients: active users holding {@code COMPANY.MANAGE} in the tenant's primary company, with an
 * email address. No SMTP configured = nothing is sent. Best effort: a mail failure is logged, never
 * retried (a retry would repeat the email to those who did get it).
 */
@Component
public class SubscriptionNoticeNotificationHandler implements DomainEventHandler {

    private static final Logger log =
            LoggerFactory.getLogger(SubscriptionNoticeNotificationHandler.class);

    static final String AUDIENCE = "COMPANY.MANAGE";

    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final ObjectProvider<JavaMailSender> mailSender;
    private final AudienceResolver audience;
    private final AppUserRepository users;
    private final ObjectMapper objectMapper;
    private final String from;

    public SubscriptionNoticeNotificationHandler(ObjectProvider<JavaMailSender> mailSender,
                                                 AudienceResolver audience,
                                                 AppUserRepository users,
                                                 ObjectMapper objectMapper,
                                                 @Value("${erp.mail.from:}") String from) {
        this.mailSender = mailSender;
        this.audience = audience;
        this.users = users;
        this.objectMapper = objectMapper;
        this.from = from == null ? "" : from.strip();
    }

    @Override
    public String eventType() {
        return DomainEventType.SUBSCRIPTION_NOTICE;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(DomainEvent event) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null || event.getCompanyId() == null) {
            return;
        }
        SubscriptionNoticePayload p;
        try {
            p = objectMapper.readValue(event.getPayload(), SubscriptionNoticePayload.class);
        } catch (Exception bad) {
            log.warn("Subscription notice {}: unreadable payload; skipped.", event.getUid());
            return;
        }
        List<Long> ids = audience.recipients(event.getCompanyId(), null, AUDIENCE, false);
        List<String> to = users.findAllById(ids).stream()
                .filter(AppUser::isActive)
                .map(AppUser::getEmail)
                .filter(e -> e != null && !e.isBlank())
                .map(String::strip)
                .distinct()
                .toList();
        if (to.isEmpty()) {
            return;
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setTo(to.toArray(String[]::new));
            if (!from.isEmpty()) {
                msg.setFrom(from);
            }
            msg.setSubject(subject(p));
            msg.setText(body(p));
            sender.send(msg);
        } catch (Exception ex) {
            log.warn("Subscription notice {}: email not sent: {}", p.noticeKey(), ex.toString());
        }
    }

    static String subject(SubscriptionNoticePayload p) {
        return switch (p.kind()) {
            case SubscriptionNoticePayload.OVERDUE -> "Your subscription payment is overdue";
            case SubscriptionNoticePayload.READ_ONLY -> "Your system is now read-only";
            case SubscriptionNoticePayload.SUSPENDED -> "Your subscription is suspended";
            default -> "Your subscription is due on " + day(p.dueDate());
        };
    }

    static String body(SubscriptionNoticePayload p) {
        String plan = p.planName() == null ? "subscription" : p.planName() + " plan";
        String text = switch (p.kind()) {
            case SubscriptionNoticePayload.OVERDUE -> "Payment for your " + plan + " was due on "
                    + day(p.dueDate()) + ". The system becomes read-only on "
                    + day(p.readOnlyFrom()) + " unless it is paid.";
            case SubscriptionNoticePayload.READ_ONLY -> "Your " + plan + " is overdue, so the "
                    + "system is read-only: you can view and export, and close the POS shift, but "
                    + "not sell or record anything new. Access is suspended on "
                    + day(p.suspendedFrom()) + ". Payment restores full access.";
            case SubscriptionNoticePayload.SUSPENDED -> "Your " + plan + " has lapsed and access "
                    + "is suspended. Administrators can still sign in to view and export. "
                    + "Please contact your provider to restore it.";
            default -> "Your " + plan + " is due on " + day(p.dueDate()) + ".";
        };
        String invoice = p.invoiceNo() == null ? ""
                : "\n\nInvoice " + p.invoiceNo() + " for " + p.invoiceAmount() + " is open.";
        return text + invoice
                + "\n\nYou can see your plan, invoices and payments under My subscription.";
    }

    private static String day(LocalDate d) {
        return d == null ? "-" : d.format(DAY);
    }
}
