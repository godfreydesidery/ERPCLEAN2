package com.erp.modules.products.domain.dto;

import com.erp.platform.common.domain.MasterStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Adds or changes a value; a null order or status keeps what it has (last, active for a new one). */
public record SaveAttributeValueRequest(@NotBlank @Size(max = 40) String value,
                                        @Min(0) @Max(32000) Integer sortOrder,
                                        MasterStatus status) {}
