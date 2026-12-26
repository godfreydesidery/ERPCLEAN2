package com.erp.modules.stock.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Gives IMEI / serial numbers to units already on the shelf (ADR-0078), e.g. when tracking is
 * switched on for an item that has stock, and never beyond the stock on hand there.
 *
 * @param locationUid a location of the active branch; null = its default, where sales are issued from
 */
public record RegisterSerialsRequest(
        @NotBlank String productUid,
        @NotEmpty @Size(max = 500) List<String> serialNumbers,
        @Size(max = 26) String locationUid
) {
    /** At the branch's default location. */
    public RegisterSerialsRequest(String productUid, List<String> serialNumbers) {
        this(productUid, serialNumbers, null);
    }
}
