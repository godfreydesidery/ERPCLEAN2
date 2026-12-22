package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request DTO to create a sales invoice draft (ADR-0008 D-12, FR-SALES-01).
 * Branch comes from RequestContext — NOT the body (brief §4b).
 * agentUid is optional; when absent the service auto-defaults to the logged-in user's
 * internal agent record (FR-SALES-15).
 * routeUid is optional; when absent the service auto-defaults from the agent's primary route
 * (FR-ROUTE-13, ADR-0012 D-6); sending null explicitly clears the default.
 * paymentTermsUid is optional (ADR-0041 D1) — an early payment-terms override for a DIRECT invoice;
 * a finalise-time override (FinaliseInvoiceRequest.paymentTermsUid) takes priority over it, and both
 * fall back to the customer's default term.
 * customerPoNumber is optional (S-09) — the customer's own LPO / purchase-order reference, printed on
 * the invoice; stored in the existing sales_invoices.customer_po_number column (max 60 chars).
 */
public record CreateSalesInvoiceRequest(
        @NotBlank String companyUid,
        @NotBlank String customerUid,
        String agentUid,
        @NotBlank String currency,
        String notes,
        String routeUid,
        String paymentTermsUid,
        @Size(max = 60) String customerPoNumber
) {
    /** Back-compat: create without a payment-terms override → resolved at finalise (customer default). */
    public CreateSalesInvoiceRequest(String companyUid, String customerUid, String agentUid,
                                     String currency, String notes, String routeUid) {
        this(companyUid, customerUid, agentUid, currency, notes, routeUid, null, null);
    }

    /** Back-compat: create without a customer PO number. */
    public CreateSalesInvoiceRequest(String companyUid, String customerUid, String agentUid,
                                     String currency, String notes, String routeUid,
                                     String paymentTermsUid) {
        this(companyUid, customerUid, agentUid, currency, notes, routeUid, paymentTermsUid, null);
    }
}
