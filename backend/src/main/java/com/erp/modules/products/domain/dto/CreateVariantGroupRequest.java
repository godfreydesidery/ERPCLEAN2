package com.erp.modules.products.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/** @param attributeUids what the group varies by, in naming order; fixed once created */
public record CreateVariantGroupRequest(@NotBlank String companyUid,
                                        @NotBlank @Size(max = 160) String name,
                                        @NotEmpty @Size(max = 4) List<@NotBlank String> attributeUids) {}
