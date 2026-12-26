package com.erp.modules.products.domain.dto;

import com.erp.platform.common.domain.MasterStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Renames an attribute, or archives / restores it. */
public record SaveProductAttributeRequest(@NotBlank @Size(max = 40) String name,
                                          MasterStatus status) {}
