package com.erp.modules.sales.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * What the dispenser says about the medicines on a sale (ADR-0087). Sent with a till sale or at
 * finalise; absent for every other sale. Entries are per product, however many lines it is on.
 */
public record SaleDispensingDto(
        @Size(max = 100) List<@Valid Line> lines,
        // Someone else who may allow a sale without a prescription (verify-authority).
        @Size(max = 26) String authorisedByUid,
        // The second person for a controlled medicine (verify-authority).
        @Size(max = 26) String witnessUid,
        @Size(max = 200) String collectedByName,
        @Size(max = 60) String collectedByIdNo) {

    public record Line(
            @NotNull Long productId,
            @Size(max = 26) String prescriptionLineUid,
            @Size(max = 255) String noPrescriptionReason) {
    }
}
