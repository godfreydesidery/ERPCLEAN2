package com.erp.modules.notifications.events;

import com.erp.modules.notifications.service.PlatformMailer;
import com.erp.modules.subscription.domain.dto.SubscriptionOperatorSummaryPayload;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventHandler;
import com.erp.platform.events.DomainEventType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code SUBSCRIPTION.OPERATOR_SUMMARY} → one plain email to the platform operator listing the
 * tenants due soon or lapsed (ADR-0075 D-5). The operator holds no roles, so the audience-based
 * notifications cannot reach them: the address is configuration, {@code
 * erp.subscriptions.operator-email}. Blank, or no email account, = nothing is sent. Best effort: a
 * mail failure is logged and never retried (tomorrow's summary supersedes it).
 */
@Component
public class SubscriptionOperatorSummaryHandler implements DomainEventHandler {

    private static final Logger log =
            LoggerFactory.getLogger(SubscriptionOperatorSummaryHandler.class);
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final PlatformMailer mailer;
    private final ObjectMapper objectMapper;
    private final String operatorEmail;

    public SubscriptionOperatorSummaryHandler(PlatformMailer mailer,
                                              ObjectMapper objectMapper,
                                              @Value("${erp.subscriptions.operator-email:}")
                                              String operatorEmail) {
        this.mailer = mailer;
        this.objectMapper = objectMapper;
        this.operatorEmail = operatorEmail == null ? "" : operatorEmail.strip();
    }

    @Override
    public String eventType() {
        return DomainEventType.SUBSCRIPTION_OPERATOR_SUMMARY;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(DomainEvent event) {
        if (operatorEmail.isEmpty() || !mailer.available()) {
            return;
        }
        try {
            SubscriptionOperatorSummaryPayload p = objectMapper.readValue(event.getPayload(),
                    SubscriptionOperatorSummaryPayload.class);
            String subject = "Subscriptions due - " + (p.day() == null ? "" : p.day().format(DAY))
                    + " (" + p.lines().size() + ")";
            String text = "Tenants due within 7 days, or already lapsed:\n\n- "
                    + String.join("\n- ", p.lines())
                    + "\n\nOpen the platform console's Subscriptions page for details.";
            mailer.send(List.of(operatorEmail), subject, text);
        } catch (Exception ex) {
            log.warn("Subscription operator summary: email not sent: {}", ex.toString());
        }
    }
}
