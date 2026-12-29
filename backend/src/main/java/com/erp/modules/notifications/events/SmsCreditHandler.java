package com.erp.modules.notifications.events;

import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.service.channel.SendingCredits;
import com.erp.modules.subscription.domain.dto.SmsCreditPayload;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventHandler;
import com.erp.platform.events.DomainEventType;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@code SUBSCRIPTION.SMS_CREDIT}: a paid SMS bundle changes the tenant's balance (ADR-0090). */
@Component
public class SmsCreditHandler implements DomainEventHandler {

    private final SendingCredits credits;
    private final ObjectMapper objectMapper;

    public SmsCreditHandler(SendingCredits credits, ObjectMapper objectMapper) {
        this.credits = credits;
        this.objectMapper = objectMapper;
    }

    @Override
    public String eventType() {
        return DomainEventType.SUBSCRIPTION_SMS_CREDIT;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(DomainEvent event) {
        SmsCreditPayload p;
        try {
            p = objectMapper.readValue(event.getPayload(), SmsCreditPayload.class);
        } catch (JsonProcessingException bad) {
            throw new IllegalStateException("Unreadable SMS credit event", bad);
        }
        credits.applyPayment(p.organisationId(), NotificationChannel.SMS, p.paymentId(),
                p.messages(), p.actorId());
    }
}
