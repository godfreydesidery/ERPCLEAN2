package com.erp.modules.pharmacy.domain.dto;

import java.util.List;

/** A patient's prescriptions and supplies. Reading it is audited. */
public record PatientHistoryDto(
        PatientDto patient,
        List<PrescriptionDto> prescriptions,
        List<DispenseDto> dispenses) {
}
