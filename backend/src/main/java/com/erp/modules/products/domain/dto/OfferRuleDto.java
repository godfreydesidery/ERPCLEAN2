package com.erp.modules.products.domain.dto;

import com.erp.modules.products.domain.enums.PromotionEffect;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;

/**
 * One offer as the price calculator sees it (ADR-0086): targets already resolved to item ids, and
 * customer, branch, coupon and use limit already judged.
 *
 * @param productIds items it covers; ignored when {@code allProducts}
 * @param unitId     the unit it is on; null = base unit, unless {@code anyUnit}
 */
public record OfferRuleDto(
        Long id, String uid, String name, PromotionEffect effect, BigDecimal effectValue,
        int priority, BigDecimal buyQty, BigDecimal getQty, boolean allProducts,
        Set<Long> productIds, Long unitId, boolean anyUnit, BigDecimal minThreshold,
        LocalDate effectiveFrom, LocalDate effectiveTo, int runDays,
        LocalTime startTime, LocalTime endTime, boolean limitedUse, boolean belowCostAllowed
) {

    public boolean multiBuy() {
        return effect == PromotionEffect.BUY_X_GET_Y || effect == PromotionEffect.N_FOR_PRICE;
    }

    /**
     * Whether the offer is running at this company time. Start is included, end is not; hours that
     * pass midnight belong to the day they started.
     */
    public boolean openAt(LocalDateTime at) {
        LocalDate day = at.toLocalDate();
        if (startTime != null && endTime != null) {
            LocalTime time = at.toLocalTime();
            if (startTime.isBefore(endTime)) {
                if (time.isBefore(startTime) || !time.isBefore(endTime)) {
                    return false;
                }
            } else if (time.isBefore(endTime)) {
                day = day.minusDays(1);
            } else if (time.isBefore(startTime)) {
                return false;
            }
        }
        return !day.isBefore(effectiveFrom) && !day.isAfter(effectiveTo) && runsOn(day.getDayOfWeek());
    }

    private boolean runsOn(DayOfWeek day) {
        return (runDays & (1 << (day.getValue() - 1))) != 0;
    }
}
