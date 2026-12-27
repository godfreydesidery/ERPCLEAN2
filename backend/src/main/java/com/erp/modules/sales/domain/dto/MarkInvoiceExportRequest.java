package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Marks a draft invoice as an export sale (ADR-0082). The document number is the proof of export. */
public record MarkInvoiceExportRequest(
        @NotBlank(message = "Enter the export document number.")
        @Size(max = 80, message = "The export document number is too long (80 characters at most).")
        String exportReference) {
}
