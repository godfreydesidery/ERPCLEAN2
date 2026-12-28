package com.erp.modules.notifications.service;

import com.erp.modules.notifications.domain.dto.AlertRecipientOptionsDto;
import com.erp.modules.notifications.domain.dto.NotificationTypeDto;
import com.erp.modules.notifications.domain.dto.SaveAlertSettingsRequest;
import com.erp.modules.notifications.domain.dto.SetCompanyTypeStateRequest;
import java.util.List;

/**
 * Notification type catalogue read + per-company toggle (ADR-0024 D-11).
 */
public interface NotificationTypeService {

    List<NotificationTypeDto> listForCompany(Long companyId);

    NotificationTypeDto setCompanyTypeState(String typeKey, Long companyId,
                                             SetCompanyTypeStateRequest req, Long actorId);

    /** Email, required flag and recipients of one alert. */
    NotificationTypeDto saveSettings(String typeKey, Long companyId, SaveAlertSettingsRequest req,
                                     Long actorId);

    /** Who may be chosen to receive the alert by email. */
    AlertRecipientOptionsDto recipientOptions(String typeKey, Long companyId);
}
