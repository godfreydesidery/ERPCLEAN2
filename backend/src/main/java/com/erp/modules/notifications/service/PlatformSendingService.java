package com.erp.modules.notifications.service;

import com.erp.modules.notifications.domain.dto.PlatformSendingDto;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import java.time.LocalDate;

/**
 * The platform operator's control over sending: usage, daily limits and stops. Root only.
 * {@code organisationUid} null means every tenant. The stop and the limit are changed separately,
 * so changing a limit can never lift a stop someone else has just set.
 */
public interface PlatformSendingService {

    /** @param day null for today */
    PlatformSendingDto view(NotificationChannel channel, LocalDate day);

    void stop(NotificationChannel channel, String organisationUid, boolean stopped, String reason);

    /** @param dailyLimit null for the default */
    void limit(NotificationChannel channel, String organisationUid, Integer dailyLimit);
}
