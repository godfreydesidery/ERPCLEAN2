package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Where a delivery order goes (ADR-0085 C-4). Opening one needs a phone and an address. On a change,
 * a field left out stays as it is; an empty {@code riderUid} takes the rider off.
 */
public record RestaurantDeliveryRequest(
        @Size(max = 30) String phone,
        @Size(max = 500) String address,
        @DecimalMin("0") @Digits(integer = 13, fraction = 4) BigDecimal feeAmount,
        @Size(max = 26) String riderUid
) {}
