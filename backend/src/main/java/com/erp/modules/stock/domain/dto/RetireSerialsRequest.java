package com.erp.modules.stock.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Takes IMEI / serial numbers off file because the units are no longer at the active branch
 * (ADR-0078). Only the numbers change: no quantity moves and nothing is posted.
 *
 * @param reason      why, kept in the audit log
 * @param locationUid only selects the location whose status is answered; null = the default
 */
public record RetireSerialsRequest(
        @NotBlank String productUid,
        @NotEmpty @Size(max = 500) List<String> serialNumbers,
        @NotBlank @Size(min = 3, max = 255) String reason,
        @Size(max = 26) String locationUid
) {
}
