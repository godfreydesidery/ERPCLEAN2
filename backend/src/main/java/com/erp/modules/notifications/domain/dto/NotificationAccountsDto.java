package com.erp.modules.notifications.domain.dto;

import com.erp.modules.notifications.domain.enums.ChannelMode;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import java.util.List;

/**
 * The accounts screen in one read.
 *
 * @param canManageTenant whether the caller may change the tenant's shared accounts and choices
 * @param secretsReady    whether this server can store passwords (a secret key is configured)
 */
public record NotificationAccountsDto(
        boolean canManageTenant,
        boolean secretsReady,
        List<ChannelChoice> channels,
        List<Provider> providers,
        List<NotificationAccountDto> accounts
) {

    /**
     * @param platformReady   whether the platform has an account turned on for this channel
     * @param platformOffered whether tenants may use the platform's account for this channel at all
     * @param ownDailyLimit   messages a day through the tenant's own accounts, or null for no limit
     * @param ownSentToday    messages sent through them today
     * @param credit          prepaid messages left for the platform's account, or null when the
     *                        channel is not prepaid
     */
    public record ChannelChoice(NotificationChannel channel, ChannelMode mode,
                                boolean platformReady, boolean platformOffered, Integer ownDailyLimit,
                                int ownSentToday, Integer credit) {
    }

    public record Provider(NotificationChannel channel, String code, String name,
                           List<ProviderField> fields) {
    }

    public record ProviderField(String key, String label, boolean secret, boolean required) {
    }
}
