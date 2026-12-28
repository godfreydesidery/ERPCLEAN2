package com.erp.modules.notifications.service;

import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.notifications.domain.entity.Notification;
import com.erp.modules.notifications.domain.entity.NotificationDelivery;
import com.erp.modules.notifications.domain.entity.NotificationPreference;
import com.erp.modules.notifications.domain.entity.NotificationType;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.domain.enums.SuppressionReason;
import com.erp.modules.notifications.repository.NotificationDeliveryRepository;
import com.erp.modules.notifications.repository.NotificationPreferenceRepository;
import com.erp.modules.notifications.repository.NotificationRepository;
import com.erp.modules.notifications.repository.NotificationTypeRepository;
import com.erp.modules.notifications.service.channel.PhoneNumbers;
import com.erp.modules.notifications.service.channel.SendingRoutes;
import com.erp.platform.common.domain.MasterStatus;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Single fan-out engine (ADR-0024 D-7).
 *
 * <p>Step sequence:
 * 1. Load the NotificationType for (company, typeKey). If inactive or company_enabled=false →
 *    log SUPPRESSED (COMPANY_TYPE_OFF) and return.
 * 2. Resolve audience via {@link AudienceResolver}. Zero recipients → optional NO_AUDIENCE
 *    diagnostic; return.
 * 3. Per recipient, per enabled channel:
 *    - muted / channel-disabled → SUPPRESSED delivery log.
 *    - idempotent insert of the notification row (ON CONFLICT DO NOTHING via unique constraint).
 *    - IN_APP → SENT immediately.
 *    - EMAIL → PENDING delivery row, sent after the commit by {@link AlertSender}.
 * 4. Render title/body/link via {@link TemplateRenderer} (D-5).
 */
@Service
public class NotificationRaiserImpl implements NotificationRaiser {

    private static final Logger log = LoggerFactory.getLogger(NotificationRaiserImpl.class);

    private static final String CHANNEL_IN_APP = "IN_APP";
    private static final String CHANNEL_SMS    = "SMS";
    private static final List<NotificationChannel> OUTSIDE_CHANNELS =
            List.of(NotificationChannel.EMAIL, NotificationChannel.SMS);

    private final NotificationTypeRepository        types;
    private final NotificationRepository            notifications;
    private final NotificationPreferenceRepository  preferences;
    private final NotificationDeliveryRepository    deliveries;
    private final AppUserRepository                 users;
    private final AudienceResolver                  audienceResolver;
    private final TemplateRenderer                  templateRenderer;
    private final AlertSender                       alertSender;
    private final SendingRoutes                       routes;
    private final AlertRecipients                   alertRecipients;

    public NotificationRaiserImpl(NotificationTypeRepository types,
                                   NotificationRepository notifications,
                                   NotificationPreferenceRepository preferences,
                                   NotificationDeliveryRepository deliveries,
                                   AppUserRepository users,
                                   AudienceResolver audienceResolver,
                                   TemplateRenderer templateRenderer,
                                   AlertSender alertSender,
                                   SendingRoutes routes,
                                   AlertRecipients alertRecipients) {
        this.types            = types;
        this.notifications    = notifications;
        this.preferences      = preferences;
        this.deliveries       = deliveries;
        this.users            = users;
        this.audienceResolver = audienceResolver;
        this.templateRenderer = templateRenderer;
        this.alertSender      = alertSender;
        this.routes      = routes;
        this.alertRecipients  = alertRecipients;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void raise(NotificationTrigger trigger) {
        // 1. Load type
        Optional<NotificationType> typeOpt =
                types.findByCompanyIdAndTypeKey(trigger.companyId(), trigger.typeKey());
        if (typeOpt.isEmpty()) {
            log.warn("NotificationRaiser: no notification_types row for company={} typeKey={}; skipping",
                     trigger.companyId(), trigger.typeKey());
            return;
        }
        NotificationType type = typeOpt.get();

        if (type.getStatus() != MasterStatus.ACTIVE || !type.isCompanyEnabled()) {
            log.debug("NotificationRaiser: type {} company={} is disabled/inactive — suppressed",
                      trigger.typeKey(), trigger.companyId());
            NotificationDelivery diag = NotificationDelivery.suppressed(
                    trigger.companyId(), trigger.typeKey(), null, CHANNEL_IN_APP,
                    "COMPANY_TYPE_OFF", trigger.triggerKey());
            deliveries.save(diag);
            return;
        }

        // Determine audience permission (use override from trigger for dynamic audience, else type's)
        String audiencePermission = trigger.audiencePermission() != null
                ? trigger.audiencePermission()
                : type.getAudiencePermission();

        // 2. Audience resolution
        List<Long> recipientIds = audienceResolver.recipients(
                trigger.companyId(), trigger.branchId(),
                audiencePermission, type.isBranchScoped());

        if (recipientIds.isEmpty()) {
            log.debug("NotificationRaiser: no recipients for type={} company={} perm={} — NO_AUDIENCE",
                      trigger.typeKey(), trigger.companyId(), audiencePermission);
            NotificationDelivery diag = NotificationDelivery.suppressed(
                    trigger.companyId(), trigger.typeKey(), null, CHANNEL_IN_APP,
                    "NO_AUDIENCE", trigger.triggerKey());
            deliveries.save(diag);
            return;
        }

        // Determine effective channels from the type's default_channels
        List<String> typeChannels = parseChannels(type.getDefaultChannels());

        // Email and SMS: only alerts that are sent one by one, only when an account can send, and only
        // to the people the company chose. Decided once here, so a blocked channel is one log row.
        Map<String, SendingRoutes.Route> channelRoutes = new HashMap<>();
        Map<String, Set<Long>> channelRecipients = new HashMap<>();
        for (NotificationChannel outside : OUTSIDE_CHANNELS) {
            String name = outside.name();
            if (!typeChannels.contains(name)) {
                continue;
            }
            SuppressionReason blocked = SuppressionReason.AWAITING_SUMMARY;
            if (OutsideAlerts.sentAtOnce(trigger.typeKey())) {
                SendingRoutes.Route route = routes.forCompany(trigger.companyId(), outside);
                channelRoutes.put(name, route);
                blocked = route.blocked();
            }
            if (blocked != null) {
                deliveries.save(NotificationDelivery.suppressed(
                        trigger.companyId(), trigger.typeKey(), null, name,
                        blocked.name(), trigger.triggerKey()));
                typeChannels = typeChannels.stream().filter(c -> !name.equals(c)).toList();
            } else {
                channelRecipients.put(name, alertRecipients.chosen(type, outside, recipientIds));
            }
        }

        // Render title, body, link once (same for all recipients)
        Map<String, String> vals       = trigger.templateValues() != null ? trigger.templateValues() : Map.of();
        String renderedTitle           = trigger.titleOverride() != null
                ? trigger.titleOverride()
                : templateRenderer.render(type.getTitleTemplate(), vals);
        String renderedBody            = trigger.bodyOverride() != null
                ? trigger.bodyOverride()
                : templateRenderer.render(type.getBodyTemplate(), vals);
        String renderedLink            = templateRenderer.render(type.getLinkRouteTemplate(),
                Map.of("sourceUid", trigger.sourceUid() != null ? trigger.sourceUid() : ""));

        // 3. Per recipient, per channel
        for (Long recipientId : recipientIds) {
            Optional<NotificationPreference> prefOpt =
                    preferences.findByCompanyIdAndUserIdAndTypeKey(
                            trigger.companyId(), recipientId, trigger.typeKey());
            boolean muted = prefOpt.map(NotificationPreference::isMuted).orElse(false);

            if (muted && !type.isRequired()) {
                for (String channel : typeChannels) {
                    deliveries.save(NotificationDelivery.suppressed(
                            trigger.companyId(), trigger.typeKey(), recipientId, channel,
                            "MUTED", trigger.triggerKey()));
                }
                continue;
            }

            // Effective channels = type defaults, filtered by user preference if present
            List<String> userChannels = prefOpt.flatMap(p -> {
                if (p.getChannelsEnabled() == null || p.getChannelsEnabled().isBlank()) {
                    return Optional.empty();
                }
                return Optional.of(parseChannels(p.getChannelsEnabled()));
            }).orElse(null);

            for (String channel : typeChannels) {
                if (channelRecipients.containsKey(channel)
                        && !channelRecipients.get(channel).contains(recipientId)) {
                    continue; // the company chose other people for this channel
                }
                // SMS goes to people the company picked, so only muting the alert stops it.
                if (userChannels != null && !CHANNEL_SMS.equals(channel) && !type.isRequired() && !userChannels.contains(channel)) {
                    deliveries.save(NotificationDelivery.suppressed(
                            trigger.companyId(), trigger.typeKey(), recipientId, channel,
                            "CHANNEL_DISABLED", trigger.triggerKey()));
                    continue;
                }

                // Idempotent insert via unique constraint (company, trigger_key, recipient, channel)
                Notification notification = new Notification(
                        trigger.companyId(), trigger.branchId(), type.getId(),
                        trigger.typeKey(), recipientId, channel,
                        type.getSeverity(),
                        truncate(renderedTitle, 200),
                        truncate(renderedBody, 1000),
                        trigger.sourceAggregateType(),
                        trigger.sourceUid(),
                        truncate(renderedLink, 200),
                        trigger.triggerKey(),
                        null);

                Notification saved;
                try {
                    saved = notifications.save(notification);
                    notifications.flush();
                } catch (DataIntegrityViolationException ex) {
                    // Unique constraint on (company_id, trigger_key, recipient_user_id, channel)
                    // — already created on a prior delivery attempt; skip (idempotent, NFR-NOTIF-02).
                    log.debug("NotificationRaiser: notification already exists for trigger={} recipient={} channel={}; skipping",
                              trigger.triggerKey(), recipientId, channel);
                    continue;
                }

                if (CHANNEL_IN_APP.equals(channel)) {
                    deliveries.save(NotificationDelivery.sent(
                            saved.getId(), trigger.companyId(), trigger.typeKey(),
                            recipientId, CHANNEL_IN_APP, trigger.triggerKey()));

                } else if (channelRoutes.containsKey(channel)) {
                    boolean sms = CHANNEL_SMS.equals(channel);
                    Optional<String> address = users.findById(recipientId)
                            .filter(u -> u.isActive())
                            .flatMap(u -> sms ? PhoneNumbers.international(u.getPhone())
                                    : Optional.ofNullable(u.getEmail()).filter(e -> !e.isBlank()));
                    if (address.isEmpty()) {
                        deliveries.save(NotificationDelivery.suppressed(
                                trigger.companyId(), trigger.typeKey(), recipientId, channel,
                                (sms ? SuppressionReason.NO_PHONE : SuppressionReason.NO_EMAIL).name(),
                                trigger.triggerKey()));
                    } else {
                        // PENDING now; sent once this transaction has committed, then SENT or FAILED.
                        NotificationDelivery pendingRow = deliveries.save(NotificationDelivery.pending(
                                saved.getId(), trigger.companyId(), trigger.typeKey(),
                                recipientId, channel, trigger.triggerKey()));
                        alertSender.sendAfterCommit(pendingRow.getId(), address.get(), saved,
                                channelRoutes.get(channel));
                    }
                }
            }
        }
    }

    private static List<String> parseChannels(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }
}
