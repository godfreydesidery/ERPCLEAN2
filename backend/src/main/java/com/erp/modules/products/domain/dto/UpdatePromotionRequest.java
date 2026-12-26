package com.erp.modules.products.domain.dto;

import com.erp.modules.parties.domain.enums.CustomerSegment;
import com.erp.modules.products.domain.enums.PromotionEffect;
import com.erp.modules.products.domain.enums.PromotionTarget;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Changes an offer (ADR-0086): every field replaces the stored one, so send them all. The code
 * cannot be changed. A below-cost allowance is given again only when {@code allowBelowCost} is true.
 */
public record UpdatePromotionRequest(
        @NotBlank @Size(max = 120) String name,
        @NotNull PromotionTarget target,
        /** Required when target = PRODUCT. */
        String targetProductUid,
        /** Required when target = CATEGORY. */
        @Size(max = 60) String targetCategory,
        @NotNull PromotionEffect effect,
        /**
         * Percent (0-100) for PERCENT_DISCOUNT and BUY_X_GET_Y (100 = the Y units are free); money
         * per unit for AMOUNT_DISCOUNT and OVERRIDE_PRICE; the price of N for N_FOR_PRICE.
         */
        @NotNull @DecimalMin("0") BigDecimal effectValue,
        @NotNull LocalDate effectiveFrom,
        @NotNull LocalDate effectiveTo,
        short priority,
        String targetCustomerUid,
        String targetBranchUid,
        /** "Spend this much on the qualifying goods"; PERCENT_DISCOUNT only. */
        BigDecimal minThreshold,
        Integer usageLimit,
        String couponCode,
        Boolean combinable,
        /** Weekdays as bits: 1 = Monday ... 64 = Sunday. Absent = 127 (every day). */
        Integer runDays,
        /** Company time, "17:00". Both times or neither; end before start = past midnight. */
        LocalTime startTime,
        LocalTime endTime,
        CustomerSegment targetSegment,
        /** The unit the offer is for; absent = the base unit (any unit for PERCENT_DISCOUNT). */
        String unitUid,
        /** X in "buy X get Y", or N in "N for a price". */
        BigDecimal buyQty,
        /** Y in "buy X get Y". */
        BigDecimal getQty,
        /** Required when target = PRODUCTS. */
        @Size(max = 500) List<String> targetProductUids,
        /** Allow this offer to sell below cost; needs SALES.BELOW_COST.OVERRIDE. */
        Boolean allowBelowCost

) {
}
