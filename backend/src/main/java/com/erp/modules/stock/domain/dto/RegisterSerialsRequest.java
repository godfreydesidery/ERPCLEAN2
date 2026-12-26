package com.erp.modules.stock.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Gives IMEI / serial numbers to units already on the shelf (ADR-0078), e.g. when tracking is
 * switched on for an item that has stock. Works on the active branch's default location, where
 * sales are issued from, and never beyond the stock on hand there.
 */
public record RegisterSerialsRequest(
        @NotBlank String productUid,
        @NotEmpty @Size(max = 500) List<String> serialNumbers
) {
}
