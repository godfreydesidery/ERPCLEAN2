package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** An action that must say why. */
public record ReasonRequest(@NotBlank @Size(max = 255) String reason) {}
