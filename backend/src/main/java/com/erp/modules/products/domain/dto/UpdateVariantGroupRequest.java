package com.erp.modules.products.domain.dto;

import com.erp.platform.common.domain.MasterStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Renames or archives a group. The products in it keep their own names either way. */
public record UpdateVariantGroupRequest(@NotBlank @Size(max = 160) String name,
                                        MasterStatus status) {}
