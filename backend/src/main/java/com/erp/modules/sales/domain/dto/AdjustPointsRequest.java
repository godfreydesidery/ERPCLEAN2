package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A correction to a customer's points, plus or minus. */
public record AdjustPointsRequest(
        @NotNull Integer points,
        @NotBlank @Size(min = 3, max = 255) String reason) {}
