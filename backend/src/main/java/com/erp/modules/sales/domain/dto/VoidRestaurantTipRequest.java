package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Cancels a tip taken by mistake; {@code authorisedByUid} is the manager who approved at the till. */
public record VoidRestaurantTipRequest(
        @NotBlank @Size(max = 255) String reason,
        @Size(max = 26) String authorisedByUid
) {}
