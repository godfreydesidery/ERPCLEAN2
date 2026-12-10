package com.erp.modules.subscription.domain.dto;

import com.erp.modules.subscription.domain.enums.BillableItem;
import com.erp.modules.subscription.domain.enums.BillingCycle;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * Set prices on the list (ADR-0075 D-1). Each row creates or replaces the price of one item and
 * cycle; rows not sent are left as they are. A null {@code amount} removes the price.
 */
public record SavePricesRequest(@NotNull @Size(min = 1, max = 64) List<@Valid Row> prices) {

    public record Row(
            @NotNull BillableItem itemCode,
            @NotNull BillingCycle billingCycle,
            @NotBlank @Pattern(regexp = "[A-Za-z]{3}") String currencyCode,
            @DecimalMin("0.00") @Digits(integer = 17, fraction = 2) BigDecimal amount) {
    }
}
