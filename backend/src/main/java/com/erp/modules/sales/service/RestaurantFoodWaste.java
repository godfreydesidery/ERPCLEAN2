package com.erp.modules.sales.service;

import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.ProductBulkPack;
import com.erp.modules.products.repository.ProductBulkPackRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.sales.domain.dto.FoodWastedPayload;
import com.erp.modules.sales.domain.entity.RestaurantOrder;
import com.erp.modules.sales.domain.entity.RestaurantOrderLine;
import com.erp.modules.sales.domain.enums.RestaurantVoidOutcome;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What a void does to stock (ADR-0085 B-2). The answer is kept on every voided line. Food that was
 * made is announced on the outbox, in the void's own transaction, and the stock module takes its
 * ingredients out: a void is never refused or slowed because stock is short.
 */
@Component
class RestaurantFoodWaste {

    private final ProductRepository products;
    private final ProductBulkPackRepository packs;
    private final OutboxPublisher outbox;

    RestaurantFoodWaste(ProductRepository products, ProductBulkPackRepository packs,
                        OutboxPublisher outbox) {
        this.products = products;
        this.packs = packs;
        this.outbox = outbox;
    }

    /** @param voided the lines just voided, add-ons included; {@code outcome} null = not asked */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(RestaurantOrder order, List<RestaurantOrderLine> voided,
                       RestaurantVoidOutcome outcome, String reason, Long actor, Instant at) {
        if (outcome == null || voided.isEmpty()) {
            return;
        }
        voided.forEach(l -> l.recordVoidOutcome(outcome));
        if (outcome != RestaurantVoidOutcome.MADE) {
            return;
        }
        List<FoodWastedPayload.LineItem> items = new ArrayList<>();
        for (RestaurantOrderLine line : voided) {
            Product product = products.findByCompanyIdAndId(order.getCompanyId(), line.getProductId())
                    .orElseThrow(() -> new IllegalStateException(
                            "An item on this order is no longer in the product list."));
            if (product.isStockable() && product.isSerialTracked()) {
                throw new IllegalArgumentException(product.getName() + " is tracked by serial number."
                        + " Void it as not made, then write the unit off in Stock Adjustments.");
            }
            BigDecimal inBase = line.getQuantity().multiply(factor(product, line.getUnitId()))
                    .setScale(6, RoundingMode.HALF_UP);
            if (inBase.signum() > 0) {
                items.add(new FoodWastedPayload.LineItem(product.getId(), product.getUid(), inBase));
            }
        }
        if (items.isEmpty()) {
            return;
        }
        outbox.publish(DomainEventType.RESTAURANT_FOOD_WASTED, DomainEventType.AGG_RESTAURANT_ORDER,
                order.getId(), order.getUid(), order.getCompanyId(), order.getBranchId(),
                new FoodWastedPayload(order.getUid(), order.getOrderNumber(), reason, at, actor,
                        items));
    }

    private BigDecimal factor(Product product, Long unitId) {
        if (product.getBaseUnit().getId().equals(unitId)) {
            return BigDecimal.ONE;
        }
        return packs.findByProductIdAndUnitId(product.getId(), unitId)
                .map(ProductBulkPack::getFactorToBase)
                .orElseThrow(() -> new IllegalStateException("The unit " + product.getName()
                        + " was ordered in is no longer set up for it."));
    }
}
