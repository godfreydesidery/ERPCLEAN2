package com.erp.modules.sales.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The batches of a draft line; an empty list goes back to automatic (ADR-0083). */
public record SetLineBatchesRequest(
        @Valid @Size(max = 50) List<LineBatchRequest> batches,
        @Size(max = 26) String expiredAuthorisedByUid
) {
}
