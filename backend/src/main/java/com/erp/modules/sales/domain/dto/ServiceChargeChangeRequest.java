package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.Size;

/**
 * Takes the service charge off an order, or puts it back (ADR-0085 A-3). A reason is needed to take
 * it off. {@code authorisedByUid} is a manager's step-up for {@code RESTAURANT.ORDER.VOID},
 * re-verified by the server and not needed when the caller holds that permission.
 */
public record ServiceChargeChangeRequest(
        @Size(max = 255) String reason,
        @Size(max = 26) String authorisedByUid
) {}
