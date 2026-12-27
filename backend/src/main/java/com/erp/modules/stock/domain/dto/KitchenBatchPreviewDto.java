package com.erp.modules.stock.domain.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.util.List;

/** What a batch would use, and what is missing for it. */
public record KitchenBatchPreviewDto(String productUid, String productName, String unitName,
                                     BigDecimal quantity, String locationUid, String locationName,
                                     List<Line> lines) {

    /** {@code shortBy} (sent as {@code short}) is the quantity missing, 0 when there is enough. */
    public record Line(String productUid, String productName, String unitName, BigDecimal quantity,
                       BigDecimal onHand, @JsonProperty("short") BigDecimal shortBy) {
    }
}
