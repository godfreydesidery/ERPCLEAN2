package com.erp.modules.stock.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request DTO: add an item found during counting to a COUNTING stock count — the item is on the
 * shelf but was not on the count sheet (a FULL count lists only items the location holds a stock
 * record for; a CYCLE count lists only the items chosen).
 */
public record AddStockCountLineRequest(
        @NotBlank @Size(max = 26) String productUid
) {}
