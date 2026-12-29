package com.erp.modules.subscription.domain.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** Add or change an SMS bundle (ADR-0090). */
public record SaveSmsBundleRequest(
        @NotBlank(message = "Enter a name for the bundle.")
        @Size(max = 60, message = "The name can have up to 60 characters.") String name,
        @NotNull(message = "Enter the number of messages.")
        @Min(value = 1, message = "A bundle has at least 1 message.")
        @Max(value = 10000000, message = "A bundle can have up to 10,000,000 messages.")
        Integer messages,
        @NotNull(message = "Enter the price.")
        @DecimalMin(value = "0.01", message = "The price must be more than 0.")
        @DecimalMax(value = "10000000000", message = "The price is too large.")
        @Digits(integer = 11, fraction = 2, message = "The price can have 2 decimals.")
        BigDecimal price,
        @NotBlank(message = "Choose the currency.")
        @Pattern(regexp = "[A-Za-z]{3}", message = "Enter a 3-letter currency, such as TZS.")
        String currencyCode,
        boolean active) {
}
