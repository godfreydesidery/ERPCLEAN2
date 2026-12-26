package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.BillDiscountReason;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * A discount off the whole bill, taken after offers (ADR-0086). Give {@code percent} or
 * {@code amount} (VAT included), not both.
 *
 * @param authorisedByUid the {@code authoriserUid} of a manager step-up for
 *                        {@code SALES.DISCOUNT.OVERRIDE}, when the discount policy needs one
 */
public record BillDiscountRequest(
        @DecimalMin("0") @DecimalMax("100") BigDecimal percent,
        @DecimalMin("0") BigDecimal amount,
        @NotNull BillDiscountReason reason,
        @Size(max = 26) String authorisedByUid
) {
}
