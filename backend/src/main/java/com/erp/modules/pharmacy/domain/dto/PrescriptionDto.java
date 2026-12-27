package com.erp.modules.pharmacy.domain.dto;

import com.erp.modules.pharmacy.domain.enums.PrescriptionStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** A prescription with what is still to be supplied. */
public record PrescriptionDto(
        Long id,
        String uid,
        String prescriptionNumber,
        String paperNumber,
        PrescriptionStatus status,
        String cancelReason,
        String patientUid,
        String patientName,
        String prescriberName,
        String prescriberRegNo,
        String facilityName,
        LocalDate prescribedOn,
        LocalDate validUntil,
        int repeatsAllowed,
        Integer repeatIntervalDays,
        boolean editable,
        Instant createdAt,
        List<PrescriptionLineDto> lines) {
}
