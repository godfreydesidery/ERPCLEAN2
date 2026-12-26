package com.erp.modules.products.domain.dto;

import com.erp.modules.parties.domain.enums.CustomerSegment;
import com.erp.modules.products.domain.enums.PromotionEffect;
import com.erp.modules.products.domain.enums.PromotionTarget;
import com.erp.platform.common.domain.MasterStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Response DTO for an offer (ADR-0029 D-6, extended by ADR-0086; fields are only added).
 *
 * @param targetProducts   the products of a PRODUCT or PRODUCTS offer; empty otherwise
 * @param belowCostAllowed a manager allowed this offer to sell below cost
 * @param belowCostItems   items the offer takes to or below cost; filled by create, change and get
 *                         one, empty in lists
 * @param timesUsed        sales that used the offer and were not voided
 */
public record PromotionDto(
        Long id, String uid, Long companyId, String code, String name, PromotionTarget target,
        Long targetProductId, String targetCategory, PromotionEffect effect, BigDecimal effectValue,
        LocalDate effectiveFrom, LocalDate effectiveTo, short priority, Long targetCustomerId,
        Long targetBranchId, BigDecimal minThreshold, Integer usageLimit, String couponCode,
        boolean combinable, MasterStatus status,
        int runDays, LocalTime startTime, LocalTime endTime, CustomerSegment targetSegment,
        Long unitId, String unitUid, BigDecimal buyQty, BigDecimal getQty,
        List<OfferProductDto> targetProducts, String targetCustomerUid, String targetBranchUid,
        boolean belowCostAllowed, List<BelowCostItemDto> belowCostItems, long timesUsed
) {
}
