package com.erp.modules.subscription.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/** Sell a tenant one SMS bundle (ADR-0090). */
public record IssueSmsInvoiceRequest(
        @NotBlank(message = "Choose a bundle.") String bundleUid,
        @NotNull(message = "Enter the due date.") LocalDate dueOn) {
}
