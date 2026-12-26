package com.erp.modules.pharmacy.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Why a prescription is cancelled. */
public record CancelPrescriptionRequestDto(@NotBlank @Size(max = 255) String reason) {
}
