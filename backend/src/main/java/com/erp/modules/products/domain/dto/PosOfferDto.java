package com.erp.modules.products.domain.dto;

import com.erp.modules.products.domain.enums.PromotionEffect;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * One single-item offer a till may apply without internet (ADR-0086).
 *
 * @param allProducts true = every product; else {@code productIds} lists them (categories are
 *                    already resolved to products)
 * @param unitId      the unit it applies to; null = the base unit, or any unit when
 *                    {@code anyUnit}
 */
public record PosOfferDto(Long id, String uid, String name, PromotionEffect effect,
                          BigDecimal effectValue, int priority, boolean allProducts,
                          List<Long> productIds, Long unitId, boolean anyUnit,
                          LocalDate effectiveFrom, LocalDate effectiveTo, int runDays,
                          LocalTime startTime, LocalTime endTime) {
}
