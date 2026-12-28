package com.erp.modules.notifications.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Where to send the test message. */
public record TestAccountRequest(@NotBlank @Size(max = 254) String to) {
}
