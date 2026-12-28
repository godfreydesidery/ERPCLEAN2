package com.erp.modules.notifications.domain.dto;

import com.erp.modules.notifications.domain.enums.NotificationChannel;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * Adds or changes a sending account. Channel, provider and {@code companyOnly} are fixed once it is
 * added. A secret left out or empty keeps the saved one.
 */
public record SaveNotificationAccountRequest(
        @NotNull NotificationChannel channel,
        @NotBlank @Size(max = 30) String provider,
        @NotBlank @Size(max = 60) String name,
        @Min(1) @Max(99) int priority,
        boolean companyOnly,
        @Size(max = 20) Map<String, @Size(max = 255) String> settings,
        @Size(max = 10) Map<String, @Size(max = 2000) String> secrets
) {

    @Override
    public String toString() {
        return "SaveNotificationAccountRequest[provider=" + provider + ", secrets=hidden]";
    }
}
