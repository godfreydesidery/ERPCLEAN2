package com.erp.modules.subscription.domain.dto;

import com.erp.modules.subscription.domain.enums.OneOffItem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** An invoice with the operator's own lines (ADR-0089). Prices exclude VAT, which is added. */
public record IssueOneOffInvoiceRequest(
        @NotBlank(message = "Choose the currency.")
        @Pattern(regexp = "[A-Za-z]{3}", message = "Enter a 3-letter currency, such as TZS.")
        String currencyCode,
        @NotNull(message = "Enter the due date.") LocalDate dueOn,
        @NotEmpty(message = "Add at least one line.")
        @Size(max = 50, message = "An invoice can have up to 50 lines.")
        List<@Valid @NotNull Line> lines) {

    public record Line(
            @NotNull(message = "Choose what the line is for.") OneOffItem item,
            @NotBlank(message = "Enter a description on every line.")
            @Size(max = 200, message = "A description can have up to 200 characters.")
            String description,
            @NotNull(message = "Enter a quantity on every line.")
            @DecimalMin(value = "0.01", message = "A quantity must be more than 0.")
            @DecimalMax(value = "100000", message = "A quantity can be up to 100,000.")
            @Digits(integer = 6, fraction = 2, message = "A quantity can have 2 decimals.")
            BigDecimal quantity,
            @NotNull(message = "Enter a price on every line.")
            @DecimalMin(value = "0", message = "A price cannot be negative.")
            @DecimalMax(value = "10000000000", message = "A price is too large.")
            @Digits(integer = 11, fraction = 2, message = "A price can have 2 decimals.")
            BigDecimal unitPrice) {
    }
}
