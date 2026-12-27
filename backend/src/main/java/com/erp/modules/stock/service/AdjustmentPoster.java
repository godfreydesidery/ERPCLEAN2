package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.BatchChoice;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.domain.enums.AdjustmentReason;
import com.erp.modules.stock.domain.enums.MovementType;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.platform.common.time.CompanyCalendar;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * One ADJUSTMENT: the movement at the current average cost, the on-hand value and the GL entry
 * (ADR-0020 D-7). Shared by manual adjustments and write-offs so the two cannot book differently.
 */
@Component
class AdjustmentPoster {

    /** {@code quantity} is signed, in base units. A null {@code batch} follows ADR-0083 D-2. */
    record Adjustment(Long companyId, Long branchId, Long locationId, Long productId,
                      String productCode, BigDecimal quantity, AdjustmentReason reason, String note,
                      Long actorId, String documentType, String documentUid,
                      Long costCentreValueId, Long departmentValueId, BatchChoice batch) {
    }

    /** Cost and value (both unsigned) are null while the product has no average cost. */
    record Posted(String movementUid, BigDecimal unitCost, BigDecimal value) {
    }

    private final StockPostingService posting;
    private final InventoryValuationService valuation;
    private final StockOnHandRepository onHands;
    private final CompanyCalendar calendar;

    AdjustmentPoster(StockPostingService posting, InventoryValuationService valuation,
                     StockOnHandRepository onHands, CompanyCalendar calendar) {
        this.posting = posting;
        this.valuation = valuation;
        this.onHands = onHands;
        this.calendar = calendar;
    }

    /** @param before the on-hand row at the location before this movement, or null */
    @Transactional(propagation = Propagation.MANDATORY)
    Posted post(Adjustment a, StockOnHand before) {
        // The cost goes on the movement row when it is written: those columns cannot be patched.
        BigDecimal avgCost = before != null ? before.getAvgCost() : null;
        BigDecimal value = avgCost == null ? null
                : a.quantity().abs().multiply(avgCost).setScale(4, RoundingMode.HALF_UP);
        BigDecimal signedValue = value == null || a.quantity().signum() > 0 ? value : value.negate();

        String movementUid = posting.post(a.companyId(), a.branchId(), a.locationId(),
                a.productId(), a.quantity(), MovementType.ADJUSTMENT,
                null, a.documentType(), a.documentUid(), a.reason().name(), a.note(),
                Instant.now(), a.actorId(), avgCost, signedValue,
                a.costCentreValueId(), a.departmentValueId(), null, null, a.batch());

        // Re-read by location: the post may have created the on-hand row.
        onHands.findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                        a.companyId(), a.branchId(), a.locationId(), a.productId())
                .ifPresent(soh -> valuation.revalueAdjustment(movementUid, soh, a.quantity(),
                        calendar.today(a.companyId()), a.costCentreValueId(),
                        a.departmentValueId(), a.productCode(), a.reason().name()));
        return new Posted(movementUid, avgCost, value);
    }
}
