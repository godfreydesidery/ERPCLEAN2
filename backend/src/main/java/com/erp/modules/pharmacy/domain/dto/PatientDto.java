package com.erp.modules.pharmacy.domain.dto;

import com.erp.platform.common.domain.MasterStatus;
import java.time.LocalDate;

/** A patient. Shown only to PHARMACY.PRESCRIPTION.VIEW holders. */
public record PatientDto(
        Long id,
        String uid,
        String fullName,
        String phone,
        LocalDate birthDate,
        MasterStatus status) {
}
