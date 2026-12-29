package com.erp.modules.subscription.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A payment the operator records; {@code paidUntil} becomes the subscription's (ADR-0069 D-8).
 *
 * <p>ADR-0075: with {@code invoiceUid} the payment settles that open invoice - the amount and
 * currency must be the invoice's, and paid-until becomes the invoice's period end ({@code paidUntil}
 * may then be left out). Without it {@code paidUntil} is required, and a date earlier than the
 * current paid-until is refused unless {@code allowEarlierPaidUntil} is true.
 *
 * <p>ADR-0089: on a one-off invoice the amount may be any part of the balance, and paid-until is not
 * used.
 */
public record RecordSubscriptionPaymentRequest(
        @NotNull @DecimalMin("0.00") @Digits(integer = 17, fraction = 2) BigDecimal amount,
        @NotBlank @Pattern(regexp = "[A-Za-z]{3}") String currencyCode,
        @NotNull LocalDate paidOn,
        LocalDate paidUntil,
        @Size(max = 100) String reference,
        @Size(max = 500) String note,
        @Size(max = 26) String invoiceUid,
        Boolean allowEarlierPaidUntil) {
}
