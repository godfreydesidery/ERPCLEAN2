package com.erp.modules.subscription.domain.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Where a tenant's invoices go (ADR-0089). Blank = its administrators. */
public record BillingEmailRequest(
        @Size(max = 160, message = "The email address is too long.")
        @Pattern(regexp = "\\s*|\\s*[^@\\s<>,;\"]+@[^@\\s<>,;\"]+\\.[^@\\s<>,;\"]+\\s*",
                message = "Enter one valid email address.")
        String billingEmail) {
}
