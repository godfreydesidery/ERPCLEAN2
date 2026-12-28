package com.erp.modules.notifications.service;

import com.erp.modules.iam.repository.UserRoleRepository;
import com.erp.modules.notifications.domain.entity.NotificationType;
import com.erp.modules.notifications.domain.entity.NotificationTypeRecipient;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.repository.NotificationTypeRecipientRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Narrows an alert's audience to the roles and people a company chose for a channel. It can only
 * narrow: a chosen person who no longer holds the alert's permission gets nothing.
 */
@Component
class AlertRecipients {

    private final NotificationTypeRecipientRepository recipients;
    private final UserRoleRepository userRoles;

    AlertRecipients(NotificationTypeRecipientRepository recipients, UserRoleRepository userRoles) {
        this.recipients = recipients;
        this.userRoles = userRoles;
    }

    /** With nobody chosen, email goes to the whole audience and paid channels to nobody. */
    Set<Long> chosen(NotificationType type, NotificationChannel channel, List<Long> audience) {
        List<NotificationTypeRecipient> rows =
                recipients.findByNotificationTypeIdAndChannel(type.getId(), channel);
        if (rows.isEmpty()) {
            return channel == NotificationChannel.EMAIL ? new HashSet<>(audience) : Set.of();
        }
        Set<Long> wanted = new HashSet<>();
        rows.stream().map(NotificationTypeRecipient::getUserId).filter(Objects::nonNull)
                .forEach(wanted::add);
        List<Long> roleIds = rows.stream().map(NotificationTypeRecipient::getRoleId)
                .filter(Objects::nonNull).toList();
        if (!roleIds.isEmpty()) {
            wanted.addAll(userRoles.findUserIdsWithAnyRoleInCompany(type.getCompanyId(), roleIds));
        }
        wanted.retainAll(audience);
        return wanted;
    }
}
