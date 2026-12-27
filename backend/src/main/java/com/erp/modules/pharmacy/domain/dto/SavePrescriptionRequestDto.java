package com.erp.modules.pharmacy.domain.dto;

import java.time.LocalDate;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Record or change a prescription. A change is refused after the first supply. */
public record SavePrescriptionRequestDto(
        @NotNull Long companyId,
        @NotBlank @Size(max = 26) String patientUid,
        @Size(max = 60) String paperNumber,
        @NotBlank @Size(max = 200) String prescriberName,
        @Size(max = 60) String prescriberRegNo,
        @Size(max = 200) String facilityName,
        @NotNull LocalDate prescribedOn,
        LocalDate validUntil,
        @Min(0) @Max(24) int repeatsAllowed,
        @Positive Integer repeatIntervalDays,
        @NotEmpty @Size(max = 50) List<@Valid PrescriptionLineRequestDto> lines) {
}
