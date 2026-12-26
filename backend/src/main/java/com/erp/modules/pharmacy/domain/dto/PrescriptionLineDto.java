package com.erp.modules.pharmacy.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import com.erp.modules.pharmacy.domain.enums.MedicineClass;

/** One medicine on a prescription; quantities are in the product's base unit. */
public record PrescriptionLineDto(
        String uid,
        int lineNo,
        Long productId,
        String productUid,
        String productName,
        String genericName,
        String strength,
        String dosageForm,
        MedicineClass medicineClass,
        String directions,
        BigDecimal qtyInBase,
        String baseUnitName,
        boolean allowEqual,
        BigDecimal allowedQty,
        BigDecimal dispensedQty,
        BigDecimal remainingQty,
        BigDecimal availableNowQty,
        LocalDate nextSupplyFrom) {
}
