package com.erp.modules.notifications.domain.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Stops or resumes sending. A reason is needed to stop. */
public record StopSendingRequest(@NotNull Boolean stopped, @Size(max = 200) String reason) {
}
