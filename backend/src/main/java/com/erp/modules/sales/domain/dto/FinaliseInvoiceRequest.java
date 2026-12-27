package com.erp.modules.sales.domain.dto;

/**
 * Request DTO to finalise a draft invoice (ADR-0008 D-7, FR-SALES-02).
 * The service validates paid-in-full from the stored payments before finalising.
 *
 * <p>ADR-0041 D1 — {@code paymentTermsUid} is an OPTIONAL override for a DIRECT (walk-in) invoice:
 * when present the service resolves it and stamps {@code payment_terms_id} (else the customer's
 * default term). It takes priority over any term already stamped at create time. SO-sourced
 * invoices already inherit the SO's term at delivery-billing time and ignore this field.
 */
public record FinaliseInvoiceRequest(
        String paymentTermsUid,
        /**
         * Below-cost approval acknowledgement (V93). Optional — clients that omit it are treated as
         * {@code false}. Only consulted when the company's below-cost policy is
         * {@code APPROVE}: the sale then goes through if this is {@code true} AND the caller holds
         * {@code SALES.BELOW_COST.OVERRIDE}. The flag on its own authorises nothing.
         */
        Boolean belowCostApproved,
        /**
         * G-44 — optional manager approval for a credit sale over the customer's credit limit: the
         * {@code authoriserUid} from a successful step-up for {@code SALES.CREDIT.OVERRIDE}. Only
         * consulted when the limit is breached and the caller does not hold that authority; the
         * server re-verifies that it names a real, active, different user who holds it in the
         * invoice's company. Clients that omit it see exactly the previous behaviour.
         */
        @jakarta.validation.constraints.Size(max = 26) String creditOverrideAuthorisedByUid,
        /** ADR-0087: what the dispenser says about the medicines; null for every other sale. */
        @jakarta.validation.Valid SaleDispensingDto dispensing
) {
    /** Back-compat: finalise with no payment-terms override → use the customer default. */
    public FinaliseInvoiceRequest() {
        this(null, null, null, null);
    }

    /** Back-compat: callers that predate the below-cost policy (V93) supply no approval. */
    public FinaliseInvoiceRequest(String paymentTermsUid) {
        this(paymentTermsUid, null, null, null);
    }

    /** Back-compat: callers that predate the credit-limit step-up (G-44) supply no approval. */
    public FinaliseInvoiceRequest(String paymentTermsUid, Boolean belowCostApproved) {
        this(paymentTermsUid, belowCostApproved, null, null);
    }

    public FinaliseInvoiceRequest(String paymentTermsUid, Boolean belowCostApproved,
                                  String creditOverrideAuthorisedByUid) {
        this(paymentTermsUid, belowCostApproved, creditOverrideAuthorisedByUid, null);
    }
}
