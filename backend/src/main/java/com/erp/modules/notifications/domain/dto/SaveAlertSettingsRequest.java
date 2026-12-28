package com.erp.modules.notifications.domain.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * A company's settings for one alert. The alert always shows in the app while it is turned on.
 *
 * @param email         also send it by email
 * @param required      users cannot mute it
 * @param emailRoleUids roles that get the email; with {@code emailUserUids} also empty, everyone who
 *                      holds the alert's permission gets it
 */
public record SaveAlertSettingsRequest(
        @NotNull Boolean email,
        @NotNull Boolean required,
        @Size(max = 50) List<String> emailRoleUids,
        @Size(max = 100) List<String> emailUserUids
) {
}
