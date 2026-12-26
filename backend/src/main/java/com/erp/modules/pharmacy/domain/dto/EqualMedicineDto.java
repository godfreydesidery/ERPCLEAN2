package com.erp.modules.pharmacy.domain.dto;

import java.math.BigDecimal;

/** Another product with the same generic name, strength, form and base unit. */
public record EqualMedicineDto(
        Long productId,
        String productUid,
        String code,
        String name,
        String genericName,
        String strength,
        String dosageForm,
        String baseUnitUid,
        String baseUnitName,
        BigDecimal inDateQty) {
}
