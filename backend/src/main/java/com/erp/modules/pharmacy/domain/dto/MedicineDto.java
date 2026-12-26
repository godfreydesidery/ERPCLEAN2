package com.erp.modules.pharmacy.domain.dto;

import java.time.Instant;
import com.erp.modules.pharmacy.domain.enums.MedicineClass;

/** Medicine details of a product. An unclassified product reads as GENERAL with null texts. */
public record MedicineDto(
        String productUid,
        String productName,
        String genericName,
        String strength,
        String dosageForm,
        MedicineClass medicineClass,
        Instant controlledSince,
        boolean batchTracked) {
}
