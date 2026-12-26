package com.erp.modules.sales.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** "What will this basket cost?" (ADR-0086). Lines are those of the sale itself. */
public record PosQuoteRequest(
        @NotBlank String sessionUid,
        @NotNull Long customerId,
        @NotBlank String currency,
        @NotEmpty @Size(max = 500) @Valid List<PosSaleRequest.LineItem> lines,
        @Valid BillDiscountRequest billDiscount
) {
}
