package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.Size;

/**
 * Request to reconcile a closed POS session — posts the variance journal (ADR-0029 D-5).
 * The variance amount is computed server-side.
 *
 * @param varianceReason why the cash did not match; required above the company's tolerance
 *                       (ADR-0084 A-6). {@code notes} is accepted as one, for older tills.
 */
public record ReconcileSessionRequest(
        String notes,
        @Size(max = 255, message = "Keep the reason under 255 characters.") String varianceReason
) {
    public ReconcileSessionRequest(String notes) {
        this(notes, null);
    }
}
