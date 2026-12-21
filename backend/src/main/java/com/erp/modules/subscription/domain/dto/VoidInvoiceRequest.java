package com.erp.modules.subscription.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Void an open invoice (ADR-0075); the reason is kept on the invoice and in the audit log. */
public record VoidInvoiceRequest(@NotBlank @Size(max = 300) String reason) {
}
