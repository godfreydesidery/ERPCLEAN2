package com.erp.modules.pharmacy.domain.dto;

import com.erp.modules.pharmacy.domain.enums.MedicineClass;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Classify a product. Replaces all four values. */
public record SaveMedicineRequestDto(
        @Size(max = 200) String genericName,
        @Size(max = 80) String strength,
        @Size(max = 40) String dosageForm,
        @NotNull MedicineClass medicineClass) {
}
