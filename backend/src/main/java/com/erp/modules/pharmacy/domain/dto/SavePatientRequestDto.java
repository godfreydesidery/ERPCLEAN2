package com.erp.modules.pharmacy.domain.dto;

import com.erp.platform.common.domain.MasterStatus;
import java.time.LocalDate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Create or change a patient. companyId is read on create only. */
public record SavePatientRequestDto(
        @NotNull Long companyId,
        @NotBlank @Size(max = 200) String fullName,
        @Size(max = 40) String phone,
        LocalDate birthDate,
        MasterStatus status) {
}
