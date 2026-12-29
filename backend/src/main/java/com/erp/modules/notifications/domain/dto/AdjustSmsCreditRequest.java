package com.erp.modules.notifications.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Add messages to a tenant's balance, or take some away with a number below zero (ADR-0090). */
public record AdjustSmsCreditRequest(
        @NotNull(message = "Enter the number of messages.")
        @Min(value = -10000000, message = "The number of messages is too large.")
        @Max(value = 10000000, message = "The number of messages is too large.")
        Integer messages,
        @NotBlank(message = "Enter the reason for this correction.")
        @Size(max = 300, message = "The reason can have up to 300 characters.") String reason) {
}
