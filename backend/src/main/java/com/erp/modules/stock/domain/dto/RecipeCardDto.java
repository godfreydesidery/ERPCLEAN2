package com.erp.modules.stock.domain.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * What one unit of a dish uses, costs and sells for (ADR-0085 B-3). Money is null when it is not
 * known; {@code cost} leaves out the ingredients named in {@code missingCost}.
 */
public record RecipeCardDto(String productUid, String productName, BigDecimal sellingPrice,
                            String currency, BigDecimal netPrice, BigDecimal cost,
                            BigDecimal marginAmount, BigDecimal foodCostPercent,
                            List<Component> components, List<String> missingCost) {

    public record Component(String productUid, String productName, String unitName,
                            BigDecimal quantity, BigDecimal yieldPercent, BigDecimal usedQuantity,
                            BigDecimal unitCost, BigDecimal cost) {
    }
}
