package com.erp.modules.products.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/** Puts an existing product in a group. The product itself does not change. */
public record LinkVariantRequest(@NotBlank String productUid,
                                 @NotEmpty List<@NotBlank String> valueUids) {}
