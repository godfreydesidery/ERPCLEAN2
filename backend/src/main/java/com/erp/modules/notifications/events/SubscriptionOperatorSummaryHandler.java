package com.erp.modules.notifications.events;

import com.erp.modules.subscription.domain.dto.SubscriptionOperatorSummaryPayload;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventHandler;
import com.erp.platform.events.DomainEventType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.format.DateTimeFormatter;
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
 * {@code SUBSCRIPTION.OPERATOR_SUMMARY} → one plain email to the platform operator listing the
 * tenants due soon or lapsed (ADR-0075 D-5). The operator holds no roles, so the audience-based
 * notifications cannot reach them: the address is configuration, {@code
 * erp.subscriptions.operator-email}. Blank, or no SMTP configured, = nothing is sent. Best effort: a
 * mail failure is logged and never retried (tomorrow's summary supersedes it).
 */
@Component
public class SubscriptionOperatorSummaryHandler implements DomainEventHandler {

    private static final Logger log =
            LoggerFactory.getLogger(SubscriptionOperatorSummaryHandler.class);
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final ObjectProvider<JavaMailSender> mailSender;
    private final ObjectMapper objectMapper;
    private final String operatorEmail;
    private final String from;

    public SubscriptionOperatorSummaryHandler(ObjectProvider<JavaMailSender> mailSender,
                                              ObjectMapper objectMapper,
                                              @Value("${erp.subscriptions.operator-email:}")
                                              String operatorEmail,
                                              @Value("${erp.mail.from:}") String from) {
        this.mailSender = mailSender;
        this.objectMapper = objectMapper;
        this.operatorEmail = operatorEmail == null ? "" : operatorEmail.strip();
        this.from = from == null ? "" : from.strip();
    }

    @Override
    public String eventType() {
        return DomainEventType.SUBSCRIPTION_OPERATOR_SUMMARY;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(DomainEvent event) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (operatorEmail.isEmpty() || sender == null) {
            return;
        }
        try {
            SubscriptionOperatorSummaryPayload p = objectMapper.readValue(event.getPayload(),
                    SubscriptionOperatorSummaryPayload.class);
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setTo(operatorEmail);
            if (!from.isEmpty()) {
                msg.setFrom(from);
            }
            msg.setSubject("Subscriptions due - " + (p.day() == null ? "" : p.day().format(DAY))
                    + " (" + p.lines().size() + ")");
            msg.setText("Tenants due within 7 days, or already lapsed:\n\n- "
                    + String.join("\n- ", p.lines())
                    + "\n\nOpen the platform console's Subscriptions page for details.");
            sender.send(msg);
        } catch (Exception ex) {
            log.warn("Subscription operator summary: email not sent: {}", ex.toString());
        }
    }
}
