package com.erp.modules.sales.domain.dto;

import java.time.LocalDate;

/**
 * A prescription typed at a till with no internet (ADR-0087). Nothing here is validated on the
 * request: an offline sale is never refused, so what is unusable only leaves the sale flagged.
 */
public record OfflinePrescriptionDto(
        String patientName,
        String patientPhone,
        String prescriberName,
        String prescriberRegNo,
        String facilityName,
        String paperNumber,
        LocalDate prescribedOn,
        String collectedByName,
        String collectedByIdNo) {
}
