package com.erp.modules.notifications.service;

import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.notifications.domain.entity.Notification;
import com.erp.modules.notifications.domain.entity.NotificationDelivery;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.repository.NotificationDeliveryRepository;
import com.erp.modules.notifications.service.channel.ChannelAdapter.OutboundMessage;
import com.erp.modules.notifications.service.channel.SendingRoutes;
import com.erp.modules.notifications.service.channel.Mailer;
import com.erp.modules.notifications.service.channel.SendingLimits;
import com.erp.modules.notifications.service.channel.SendFailure;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Sends alert emails and SMS after the business transaction has committed, on its own threads, so a slow
 * mail server never holds up a sale, an approval or the in-app alert (ADR-0024 D-6).
 *
 * <p>The caller first saves a PENDING {@link NotificationDelivery}; this class moves it to SENT or
 * FAILED, or to SUPPRESSED when the operator's stop or daily limit holds it back. A restart in between loses the email and leaves the row PENDING (BR-NOTIF-09).
 *
 * <p>It is always present. It used to exist only when Spring's mail sender did, a condition that was
 * checked before that sender was created, so it never existed and no alert email was ever sent.
 */
@Component
public class AlertSender {

    private static final Logger log = LoggerFactory.getLogger(AlertSender.class);

    private final NotificationDeliveryRepository deliveries;
    private final CompanyRepository              companies;
    private final Mailer                         mailer;
    private final SendingLimits                  limits;
    private final SendQueue                      queue;
    private final LowCreditWarning               lowCredit;

    public AlertSender(NotificationDeliveryRepository deliveries,
                       CompanyRepository companies,
                       Mailer mailer,
                       SendingLimits limits,
                       SendQueue queue,
                       LowCreditWarning lowCredit) {
        this.deliveries = deliveries;
        this.companies  = companies;
        this.mailer     = mailer;
        this.limits     = limits;
        this.queue      = queue;
        this.lowCredit  = lowCredit;
    }

    /** Queues the message for when the current transaction commits; nothing is sent if it rolls back. */
    public void sendAfterCommit(Long deliveryId, String to, Notification notification,
                                SendingRoutes.Route route) {
        queue.afterCommit("alert delivery id=" + deliveryId,
                () -> sendNow(deliveryId, to, notification, route));
    }

    /** Sends and records the outcome. No transaction is open while the provider is contacted. */
    void sendNow(Long deliveryId, String to, Notification notification,
                 SendingRoutes.Route route) {
        Optional<NotificationDelivery> found = deliveries.findPendingByIdAndCompanyId(
                deliveryId, notification.getCompanyId());
        if (found.isEmpty()) {
            log.warn("AlertSender: delivery id={} not found or already done", deliveryId);
            return;
        }
        NotificationDelivery delivery = found.get();
        SendingLimits.Permit permit = limits.take(
                route.organisationId(), NotificationChannel.valueOf(delivery.getChannel()),
                route.platformAccounts());
        if (permit.blocked() != null) {
            delivery.heldBack(permit.blocked().name());
            deliveries.save(delivery);
            warnIfLow(permit);
            return;
        }
        try {
            delivery.sentThrough(mailer.send(route, message(to, notification)));
            delivery.complete(true, null);
        } catch (SendFailure failure) {
            delivery.complete(false, failure.getMessage());
            if (failure.certainlyNotSent()) {
                limits.refused(permit);
            }
        }
        deliveries.save(delivery);
        warnIfLow(permit);
    }

    private void warnIfLow(SendingLimits.Permit permit) {
        if (permit.platformAccount() && permit.organisationId() != null) {
            lowCredit.check(permit.organisationId(), permit.channel());
        }
    }

    /** The tenant's name as the sender's name, and replies to the company's contact address. */
    OutboundMessage message(String to, Notification notification) {
        Optional<Company> company = notification.getCompanyId() == null ? Optional.empty()
                : companies.findWithOrganisationByCompanyId(notification.getCompanyId());
        String senderName = company
                .map(c -> c.getOrganisation() != null ? c.getOrganisation().getName() : c.getName())
                .orElse(null);
        String replyTo = company.map(Company::getContactEmail).orElse(null);
        return new OutboundMessage(to, notification.getTitle(), notification.getBody(),
                senderName, replyTo);
    }
}
