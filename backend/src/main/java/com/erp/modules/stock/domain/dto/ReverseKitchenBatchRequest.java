package com.erp.modules.stock.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Why a kitchen batch is undone. */
public record ReverseKitchenBatchRequest(@NotBlank @Size(max = 255) String reason) {
}
