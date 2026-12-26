package com.erp.modules.sales.domain.dto;

import jakarta.validation.Valid;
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
        @NotEmpty @Valid List<DeliveryLineRequest> lines
) {
    public record DeliveryLineRequest(
            @NotBlank String salesOrderLineUid,
            /**
             * Quantity in the sales-order line's OWN unit (the unit it was ordered and priced in,
             * e.g. 1 Crate) — converted to base with that line's factor for stock (SAL-01).
             */
            @NotNull BigDecimal qtyDelivered,
            /** ADR-0078: one IMEI / serial number per base unit, for a tracked product only. */
            @Size(max = 500) List<String> serialNumbers,
            /** ADR-0083: the batches picked, in base units; null or empty = automatic. */
            @Valid @Size(max = 50) List<LineBatchRequest> batches,
            /** ADR-0083: the manager who allowed an expired batch. */
            @Size(max = 26) String expiredAuthorisedByUid
    ) {
        /** Back-compat: a line with no batches named. */
        public DeliveryLineRequest(String salesOrderLineUid, BigDecimal qtyDelivered,
                                   List<String> serialNumbers) {
            this(salesOrderLineUid, qtyDelivered, serialNumbers, null, null);
        }

        /** Back-compat: a line with no IMEI / serial numbers. */
        public DeliveryLineRequest(String salesOrderLineUid, BigDecimal qtyDelivered) {
            this(salesOrderLineUid, qtyDelivered, null);
        }
    }
}
