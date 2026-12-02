package com.erp.modules.iam.domain.dto;

import jakarta.validation.constraints.Size;

/**
 * Body of {@code PUT /api/v1/organisations/uid/{uid}/brand-color} (V118). {@code brandColor} is
 * {@code #rrggbb}; null or blank clears it back to the product default.
 */
public record SetBrandColorRequest(@Size(max = 16) String brandColor) {
}
