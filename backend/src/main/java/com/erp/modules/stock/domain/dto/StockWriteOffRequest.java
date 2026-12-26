package com.erp.modules.stock.domain.dto;

import com.erp.modules.stock.domain.enums.WriteOffReason;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * Creates a write-off, or replaces a draft. Quantities are in base units. No location = the branch's
 * default stock location, or the one the draft already has.
 */
public record StockWriteOffRequest(
        String locationUid,
        @NotNull(message = "Choose a reason.") WriteOffReason reason,
        @Size(max = 500, message = "The note is too long.") String note,
        @NotEmpty(message = "Add at least one item.")
        @Size(max = 500, message = "A write-off can hold at most 500 lines.")
        List<@Valid @NotNull Line> lines) {

    /** A null or blank {@code batchUid} is stock with no batch. */
    public record Line(
            @NotBlank(message = "Choose a product.") String productUid,
            String batchUid,
            @NotNull(message = "Enter a quantity.")
            @DecimalMin(value = "0", inclusive = false, message = "The quantity must be more than zero.")
            @Digits(integer = 13, fraction = 6, message = "The quantity has too many digits.")
            BigDecimal quantity) {
    }
}
