package com.erp.modules.pharmacy.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** One stock movement of one batch. lotNumber null = stock with no batch. */
public record ControlledRegisterRowDto(
        Instant postedAt,
        String locationUid,
        String locationName,
        String lotNumber,
        LocalDate expiryDate,
        String movementType,
        String documentType,
        String documentNumber,
        BigDecimal quantity,
        BigDecimal balance,
        String patientName,
        String prescriberName,
        String prescriberRegNo,
        String prescriptionNumber,
        String customerName,
        String dispensedByName,
        String witnessedByName) {
}
