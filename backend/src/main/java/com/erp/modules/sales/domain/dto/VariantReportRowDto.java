package com.erp.modules.sales.domain.dto;

import com.erp.modules.products.domain.dto.VariantAttributeDto;
import java.math.BigDecimal;
import java.util.List;

/**
 * One variant (an ordinary product) on the Stock and Sales by Variant report. Quantities are in the
 * product's base unit ({@code baseUnit}).
 *
 * @param attributes  the variant's values in the group's naming order (Storage, then Colour)
 * @param onHand      null when the caller may not see stock
 * @param qtySold     net of till returns; null when the caller may not see sales
 * @param salesAmount VAT-inclusive, net of till returns, in the company's base currency; null when
 *                    the caller may not see sales
 */
public record VariantReportRowDto(
        String productUid,
        String productCode,
        String productName,
        List<VariantAttributeDto> attributes,
        String baseUnit,
        BigDecimal onHand,
        BigDecimal qtySold,
        BigDecimal salesAmount) {}
