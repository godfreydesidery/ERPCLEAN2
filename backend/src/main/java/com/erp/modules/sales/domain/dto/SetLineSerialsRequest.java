package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The IMEI / serial numbers of a draft invoice line, replacing what was there (ADR-0078). */
public record SetLineSerialsRequest(@NotNull @Size(max = 500) List<String> serialNumbers) {
}
