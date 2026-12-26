package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CreateDeliveryRequest(
        @NotBlank String salesOrderUid,
        @NotNull LocalDate deliveryDate,
        String notes,
        @NotEmpty List<DeliveryLineRequest> lines
) {
    public record DeliveryLineRequest(
            @NotBlank String salesOrderLineUid,
            /**
             * Quantity in the sales-order line's OWN unit (the unit it was ordered and priced in,
             * e.g. 1 Crate) — converted to base with that line's factor for stock (SAL-01).
             */
            @NotNull BigDecimal qtyDelivered,
            /** ADR-0078: one IMEI / serial number per base unit, for a tracked product only. */
            @Size(max = 500) List<String> serialNumbers
    ) {
        /** Back-compat: a line with no IMEI / serial numbers. */
        public DeliveryLineRequest(String salesOrderLineUid, BigDecimal qtyDelivered) {
            this(salesOrderLineUid, qtyDelivered, null);
        }
    }
}
