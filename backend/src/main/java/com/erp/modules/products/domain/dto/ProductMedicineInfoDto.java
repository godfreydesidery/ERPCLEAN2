package com.erp.modules.products.domain.dto;

import com.erp.modules.pharmacy.domain.enums.MedicineClass;

/** The medicine details a product list carries (ADR-0087); null on a product with none. */
public record ProductMedicineInfoDto(
        String genericName,
        String strength,
        String dosageForm,
        MedicineClass medicineClass) {
}
