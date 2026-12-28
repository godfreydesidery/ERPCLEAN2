package com.erp.modules.notifications.domain.dto;

import com.erp.modules.notifications.domain.enums.NotificationAccountStatus;
import jakarta.validation.constraints.NotNull;

/** Turns an account on or off, or archives it, which erases its credentials. */
public record ChangeAccountStatusRequest(@NotNull NotificationAccountStatus status) {
}
