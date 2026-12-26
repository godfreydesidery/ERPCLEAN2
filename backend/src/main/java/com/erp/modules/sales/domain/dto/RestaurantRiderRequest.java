package com.erp.modules.sales.domain.dto;

import com.erp.platform.common.domain.MasterStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Adds or changes a rider (ADR-0085 C-3). {@code branchUid} is read only when adding. */
public record RestaurantRiderRequest(
        @Size(max = 26) String branchUid,
        @NotBlank @Size(max = 120) String name,
        @Size(max = 30) String phone,
        MasterStatus status
) {}
