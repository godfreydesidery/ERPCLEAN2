package com.erp.modules.subscription.domain.dto;

import com.erp.modules.subscription.domain.enums.PaymentMethodKind;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Add or change one way to pay the platform (ADR-0089). A blank currency means any currency. */
public record SavePaymentMethodRequest(
        @NotNull(message = "Choose bank or mobile money.") PaymentMethodKind kind,
        @NotBlank(message = "Enter the bank or mobile money service.") @Size(max = 120)
        String providerName,
        @NotBlank(message = "Enter the account name.") @Size(max = 120) String accountName,
        @NotBlank(message = "Enter the account or phone number.") @Size(max = 60) String accountNo,
        @Size(max = 120) String bankBranch,
        @Pattern(regexp = "|[A-Za-z0-9]{8}|[A-Za-z0-9]{11}",
                message = "A SWIFT code has 8 or 11 letters and digits.") String swiftBic,
        @Pattern(regexp = "|[A-Za-z]{3}", message = "Enter a 3-letter currency, such as TZS.")
        String currencyCode,
        @Size(max = 300) String instructions,
        @Min(0) @Max(999) int sortOrder,
        boolean active) {
}
