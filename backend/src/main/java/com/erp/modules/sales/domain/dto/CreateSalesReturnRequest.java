package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Request to create a sales return / RMA against a delivery (ADR-0021 D-11, Stage 2).
 *
 * <p>The return is created directly in CONFIRMED status (stock-in + COGS-reversal event +
 * credit note all happen on create). RET-#### allocated at create.
 */
public record CreateSalesReturnRequest(
        @NotNull String deliveryUid,
        @NotNull LocalDate returnDate,
        String reason,
        @NotEmpty List<ReturnLineRequest> lines
) {
    /**
     * Per-line return qty.
     *
     * @param deliveryLineUid  the delivery line being returned
     * @param qtyReturned      quantity to return, in the product's BASE unit (compare it with the
     *                         delivery line's {@code qtyDeliveredBase − returnedQtyBase}); the
     *                         return line also records it in the delivery line's unit
     */
    public record ReturnLineRequest(
            @NotNull String deliveryLineUid,
            @NotNull BigDecimal qtyReturned,
            /** ADR-0078: which units came back, when the line was delivered with numbers. */
            @Size(max = 500) List<String> serialNumbers
    ) {
        /** Back-compat: a line with no IMEI / serial numbers. */
        public ReturnLineRequest(String deliveryLineUid, BigDecimal qtyReturned) {
            this(deliveryLineUid, qtyReturned, null);
        }
    }
}
