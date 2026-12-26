package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Why a voucher is cancelled. */
public record CancelVoucherRequest(@NotBlank @Size(min = 3, max = 255) String reason) {}
