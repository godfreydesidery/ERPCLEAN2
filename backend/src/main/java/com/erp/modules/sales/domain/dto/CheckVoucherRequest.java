package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Looking up a voucher by the code the customer holds. */
public record CheckVoucherRequest(@NotBlank @Size(max = 40) String code) {

    @Override
    public String toString() {
        return "CheckVoucherRequest[code=****]";
    }
}
