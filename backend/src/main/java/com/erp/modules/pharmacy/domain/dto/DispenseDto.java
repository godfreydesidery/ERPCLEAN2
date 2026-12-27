package com.erp.modules.pharmacy.domain.dto;

import com.erp.modules.pharmacy.domain.enums.DispenseKind;
import java.math.BigDecimal;
import java.time.Instant;
import com.erp.modules.pharmacy.domain.enums.MedicineClass;

/** One row of the dispensing record; a negative quantity is a void or a return. */
public record DispenseDto(
        String uid,
        DispenseKind kind,
        Instant dispensedAt,
        String invoiceUid,
        String invoiceNumber,
        String productUid,
        String productName,
        MedicineClass medicineClass,
        BigDecimal qtyInBase,
        String patientUid,
        String patientName,
        String prescriptionUid,
        String prescriptionNumber,
        String noPrescriptionReason,
        String authorisedByName,
        String witnessedByName,
        String dispensedByName,
        String collectedByName,
        String collectedByIdNo) {
}
