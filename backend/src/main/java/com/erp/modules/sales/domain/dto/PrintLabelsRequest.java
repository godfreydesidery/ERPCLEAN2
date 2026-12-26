package com.erp.modules.sales.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Shelf or barcode labels to print on an A4 sheet (#493). */
public record PrintLabelsRequest(
        @NotNull Long companyId,
        @NotNull Kind kind,
        @NotEmpty @Size(max = 500) @Valid List<Item> items
) {
    /** SHELF: big price for the shelf edge. BARCODE: big barcode to stick on the item. */
    public enum Kind { SHELF, BARCODE }

    public record Item(@NotBlank String productUid, @Min(1) @Max(1000) int copies) {}
}
