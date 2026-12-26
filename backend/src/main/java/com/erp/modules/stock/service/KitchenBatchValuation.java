package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.repository.StockOnHandRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves cost from ingredients to what was made of them (ADR-0085 B-4). There is no journal, so the
 * company's total stock value must come out the same to the last digit: whatever is taken off the
 * ingredients is put on the batch. Unlike a sale, a batch names its location, so each step works on
 * that location's row. All steps run before the quantity itself is posted.
 */
@Component
class KitchenBatchValuation {

    private static final int SCALE = 4;

    private final StockOnHandRepository onHands;

    KitchenBatchValuation(StockOnHandRepository onHands) {
        this.onHands = onHands;
    }

    /** Unit cost and value of what was taken; both null while the item has no cost. */
    record Cost(BigDecimal unitCost, BigDecimal value) {
    }

    /** Takes an ingredient's cost off its row, at average cost. An issue never moves the average. */
    @Transactional(propagation = Propagation.MANDATORY)
    Cost take(StockOnHand row, BigDecimal quantity) {
        BigDecimal avg = averageOf(row);
        if (avg == null) {
            return new Cost(null, null);
        }
        BigDecimal value = quantity.multiply(avg).setScale(SCALE, RoundingMode.HALF_UP);
        row.applyCostRecompute(avg, row.getOnHandValue().subtract(value), null);
        onHands.save(row);
        return new Cost(avg, value);
    }

    /** Puts back exactly what {@link #take} took off, when a batch is reversed. */
    @Transactional(propagation = Propagation.MANDATORY)
    void putBack(StockOnHand row, BigDecimal value) {
        if (value == null || value.signum() == 0) {
            return;
        }
        row.applyCostRecompute(row.getAvgCost(), row.getOnHandValue().add(value), null);
        onHands.save(row);
    }

    /**
     * Adds a batch's cost to its item. The new average is the company's value over its quantity, the
     * other rows are valued at it, and the receiving row takes the remainder, so the total rises by
     * exactly {@code value}.
     *
     * <p>One case differs, as on a goods receipt: an item sold below zero before it ever had a cost.
     * Those sales booked no cost and are listed on GL Posting Exceptions; posting them later assumes
     * the stock left is worth its quantity times the first cost, so it is valued that way here.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    void receive(StockOnHand row, BigDecimal quantity, BigDecimal value) {
        List<StockOnHand> all = onHands.findByCompanyIdAndProductId(row.getCompanyId(),
                row.getProductId());
        BigDecimal oldQuantity = BigDecimal.ZERO;
        BigDecimal oldValue = BigDecimal.ZERO;
        for (StockOnHand r : all) {
            oldQuantity = oldQuantity.add(r.getQuantity());
            oldValue = oldValue.add(r.getOnHandValue());
        }
        BigDecimal oldAvg = averageOf(row);
        if (oldAvg == null && value.signum() == 0) {
            return;   // still no cost for it
        }
        BigDecimal newQuantity = oldQuantity.add(quantity);
        BigDecimal newValue = oldValue.add(value);
        BigDecimal avg;
        if (oldAvg == null && oldQuantity.signum() < 0) {
            avg = value.divide(quantity, SCALE, RoundingMode.HALF_UP);
            newValue = newQuantity.multiply(avg).setScale(SCALE, RoundingMode.HALF_UP);
        } else if (newQuantity.signum() > 0 && newValue.signum() >= 0) {
            avg = newValue.divide(newQuantity, SCALE, RoundingMode.HALF_UP);
        } else {
            avg = oldAvg != null ? oldAvg : value.divide(quantity, SCALE, RoundingMode.HALF_UP);
        }
        BigDecimal others = BigDecimal.ZERO;
        for (StockOnHand r : all) {
            if (Objects.equals(r.getId(), row.getId())) {
                continue;
            }
            BigDecimal worth = r.getQuantity().multiply(avg).setScale(SCALE, RoundingMode.HALF_UP);
            r.applyCostRecompute(avg, worth, null);
            onHands.save(r);
            others = others.add(worth);
        }
        row.applyCostRecompute(avg, newValue.subtract(others), null);
        onHands.save(row);
    }

    /** Every row of an item carries the company's average; a row just created has none yet. */
    private BigDecimal averageOf(StockOnHand row) {
        if (row.getAvgCost() != null) {
            return row.getAvgCost();
        }
        return onHands.findByCompanyIdAndProductId(row.getCompanyId(), row.getProductId()).stream()
                .map(StockOnHand::getAvgCost).filter(Objects::nonNull).findFirst().orElse(null);
    }
}
