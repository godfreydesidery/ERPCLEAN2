package com.erp.modules.notifications.events;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.notifications.domain.entity.SubscriptionBillingEmail;
import com.erp.modules.notifications.repository.SubscriptionBillingEmailRepository;
import com.erp.modules.notifications.service.AudienceResolver;
import com.erp.modules.notifications.service.BillingEmailSender;
import com.erp.modules.notifications.service.SendQueue;
import com.erp.modules.subscription.domain.dto.SubscriptionBillingEmailPayload;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventHandler;
import com.erp.platform.events.DomainEventType;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code SUBSCRIPTION.BILLING_EMAIL} → one email per address (ADR-0089): the tenant's billing
 * address, or its active administrators. Records every address first, in the event's own
 * transaction, so a repeated event sends nothing twice; the sending itself follows the commit.
 */
@Component
public class SubscriptionBillingEmailHandler implements DomainEventHandler {

    static final String NOBODY =
            "No billing email is set, and no administrator has an email address.";

    private final AudienceResolver audience;
    private final AppUserRepository users;
    private final SubscriptionBillingEmailRepository emails;
    private final BillingEmailSender sender;
    private final SendQueue queue;
    private final ObjectMapper objectMapper;

    public SubscriptionBillingEmailHandler(AudienceResolver audience, AppUserRepository users,
                                           SubscriptionBillingEmailRepository emails,
                                           BillingEmailSender sender, SendQueue queue,
                                           ObjectMapper objectMapper) {
        this.audience = audience;
        this.users = users;
        this.emails = emails;
        this.sender = sender;
        this.queue = queue;
        this.objectMapper = objectMapper;
    }

    @Override
    public String eventType() {
        return DomainEventType.SUBSCRIPTION_BILLING_EMAIL;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(DomainEvent event) {
        SubscriptionBillingEmailPayload payload;
        try {
            payload = objectMapper.readValue(event.getPayload(),
                    SubscriptionBillingEmailPayload.class);
        } catch (JsonProcessingException bad) {
            throw new IllegalStateException("Unreadable billing email event", bad);
        }
        List<String> to = payload.billingEmail() != null ? List.of(payload.billingEmail())
                : administrators(event.getCompanyId());
        if (to.isEmpty()) {
            SubscriptionBillingEmail nobody = row(event, payload, "");
            nobody.failed(NOBODY);
            emails.save(nobody);
            return;
        }
        for (String address : to) {
            Long id = emails.save(row(event, payload, address)).getId();
            queue.afterCommit("billing email id=" + id, () -> sender.send(id, payload));
        }
    }

    private List<String> administrators(Long companyId) {
        List<Long> ids = audience.recipients(companyId, null,
                SubscriptionNoticeNotificationHandler.AUDIENCE, false);
        return users.findAllById(ids).stream()
                .filter(AppUser::isActive)
                .map(AppUser::getEmail)
                .filter(e -> e != null && !e.isBlank())
                .map(e -> e.strip().toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
    }

    private static SubscriptionBillingEmail row(DomainEvent event,
                                                SubscriptionBillingEmailPayload p, String to) {
        return new SubscriptionBillingEmail(p.organisationId(), p.kind(), p.invoiceId(),
                p.paymentId(), event.getUid(), to, p.requestedBy());
    }
}
