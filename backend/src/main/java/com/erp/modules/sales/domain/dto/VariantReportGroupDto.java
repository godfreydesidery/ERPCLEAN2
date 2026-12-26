package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * One variant group with its variants. The totals cover the variants listed, so with an attribute
 * filter they are the totals of the matching variants only.
 *
 * @param mixedUnits true when the listed variants are kept in different base units. Quantities are
 *                   then not added together: {@code baseUnit}, {@code onHand} and {@code qtySold}
 *                   are null, while {@code salesAmount} (money) is still a total
 */
public record VariantReportGroupDto(
        String groupUid,
        String groupName,
        String baseUnit,
        boolean mixedUnits,
        BigDecimal onHand,
        BigDecimal qtySold,
        BigDecimal salesAmount,
        List<VariantReportRowDto> variants) {}
