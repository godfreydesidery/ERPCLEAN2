package com.erp.modules.stock.domain.dto;

import com.erp.modules.stock.domain.enums.ClaimStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record WriteOffClaimRequest(
        String supplierUid,
        @NotNull(message = "Choose the claim status.") ClaimStatus status,
        @Size(max = 60, message = "The reference is too long.") String reference) {
}
