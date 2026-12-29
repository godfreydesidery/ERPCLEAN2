package com.erp.modules.notifications.domain.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * One channel as the platform operator sees it: its stop and default limit, and each tenant's
 * messages on {@code day}.
 *
 * @param defaultDailyLimit messages per tenant and day through the platform's accounts
 */
public record PlatformSendingDto(LocalDate day, LocalDate today, boolean stopped, String stopReason,
                                 int defaultDailyLimit, List<TenantSending> tenants) {

    /**
     * @param ownDailyLimit this tenant's own limit, or null when the default applies
     * @param dailyLimit    the limit that applies
     * @param platform      through the platform's accounts, on the chosen day
     * @param own           through the tenant's own accounts, on the chosen day
     * @param ownAccountLimit messages a day through its own accounts, or null for no limit
     * @param last30Days    messages through the platform's accounts in the 30 days up to that day
     * @param credit        prepaid messages left, or null when it never had any
     */
    public record TenantSending(String organisationUid, String name, boolean stopped,
                                String stopReason, Integer ownDailyLimit, int dailyLimit,
                                Count platform, Count own, Integer ownAccountLimit,
                                long last30Days, Integer credit) {
    }

    /**
     * @param used     sent, or possibly sent
     * @param refused  refused by the mail server
     * @param heldBack not sent because of a stop, the daily limit or no prepaid messages left
     */
    public record Count(int used, int refused, int heldBack) {

        public static final Count NONE = new Count(0, 0, 0);
    }
}
