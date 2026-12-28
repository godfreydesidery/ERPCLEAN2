package com.erp.modules.notifications.domain.dto;

import com.erp.modules.notifications.domain.enums.NotificationAccountStatus;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import java.time.Instant;
import java.util.Map;

/**
 * A sending account as shown to an administrator. Secrets are never returned: {@code savedSecrets}
 * holds only their last characters.
 *
 * @param companyOnly       used by the active company only, not the whole tenant
 * @param editable          whether the caller may change it
 * @param secretsUnreadable the saved secrets can no longer be opened and must be typed again
 */
public record NotificationAccountDto(
        String uid,
        NotificationChannel channel,
        String provider,
        String name,
        int priority,
        NotificationAccountStatus status,
        boolean companyOnly,
        boolean editable,
        Map<String, String> settings,
        Map<String, String> savedSecrets,
        boolean secretsUnreadable,
        Instant lastTestedAt,
        Instant lastSentAt,
        Instant lastFailedAt,
        String lastError
) {
}
