package com.erp.modules.products.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/** @param values the first values, in order; may be empty */
public record CreateProductAttributeRequest(@NotBlank String companyUid,
                                            @NotBlank @Size(max = 40) String name,
                                            @Size(max = 100) List<@NotBlank @Size(max = 40) String> values) {}
