package com.erp.modules.sales.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Optional body of "Post sale": the IMEI / serial numbers of a held sale's tracked items (ADR-0078). */
public record PostHeldSaleRequest(@Valid @Size(max = 200) List<Line> lines) {

    /** @param lineIndex the line's position in the held sale, from {@code serialLines} */
    public record Line(@Min(0) int lineIndex, @NotNull @Size(max = 500) List<String> serialNumbers) {
    }
}
