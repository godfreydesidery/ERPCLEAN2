package com.erp.modules.pharmacy.domain.dto;

import java.math.BigDecimal;

/** A medicine that is or was controlled, so it has a register. */
public record ControlledProductDto(
        Long productId,
        String productUid,
        String code,
        String name,
        String genericName,
        String strength,
        String dosageForm,
        String baseUnitName,
        BigDecimal onHandQty) {
}
