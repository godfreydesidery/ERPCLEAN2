package com.erp.modules.subscription.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Why a payment on a one-off invoice no longer counts (ADR-0089). */
public record CancelPaymentRequest(
        @NotBlank(message = "Enter the reason for cancelling this payment.")
        @Size(max = 300, message = "The reason can have up to 300 characters.")
        String reason) {
}
