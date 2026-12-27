package com.erp.modules.stock.events;

import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.sales.domain.dto.FoodWastedPayload;
import com.erp.modules.stock.domain.enums.AdjustmentReason;
import com.erp.modules.stock.domain.enums.MovementType;
import com.erp.modules.stock.service.InventoryGlPoster;
import com.erp.modules.stock.service.InventoryGlPoster.CogsLeg;
import com.erp.modules.stock.service.InventoryValuationService;
import com.erp.modules.stock.service.RecipeExplosionResolver;
import com.erp.modules.stock.service.StockPostingService;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventHandler;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.IdempotencyGuard;
import com.erp.platform.security.RequestContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumes {@code RESTAURANT.FOOD.WASTED} (ADR-0085 B-2): takes what a voided, already made item used
 * out of the branch's stock as {@code ADJUSTMENT} / {@code WASTE}, exactly the ingredients a sale of
 * it would have used, and books DR FOOD_WASTE / CR INVENTORY at average cost.
 *
 * <p>The food is gone whatever the records say, so stock may go below zero, as it may on a sale. An
 * ingredient with no cost yet moves quantity only, as on a write-off.
 */
@Component
public class FoodWasteStockHandler implements DomainEventHandler {

    private static final Logger log = LoggerFactory.getLogger(FoodWasteStockHandler.class);

    static final String CONSUMER = "STOCK.FOOD_WASTE";
    static final String DOC_TYPE = "RESTAURANT_ORDER";
    private static final int NOTE_MAX = 500;
    private static final int QTY_SCALE = 6;

    private final IdempotencyGuard          guard;
    private final StockPostingService       posting;
    private final ProductService            productService;
    private final RecipeExplosionResolver   explosion;
    private final InventoryValuationService valuation;
    private final InventoryGlPoster         glPoster;
    private final ObjectMapper              objectMapper;
    private final CompanyCalendar           calendar;

    public FoodWasteStockHandler(IdempotencyGuard guard, StockPostingService posting,
                                 ProductService productService, RecipeExplosionResolver explosion,
                                 InventoryValuationService valuation, InventoryGlPoster glPoster,
                                 ObjectMapper objectMapper, CompanyCalendar calendar) {
        this.guard          = guard;
        this.posting        = posting;
        this.productService = productService;
        this.explosion      = explosion;
        this.valuation      = valuation;
        this.glPoster       = glPoster;
        this.objectMapper   = objectMapper;
        this.calendar       = calendar;
    }

    @Override
    public String eventType() {
        return DomainEventType.RESTAURANT_FOOD_WASTED;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(DomainEvent event) {
        if (guard.alreadyProcessed(CONSUMER, event.getUid())) {
            return;
        }
        FoodWastedPayload payload = deserialise(event.getPayload());
        RequestContext.Principal previous = RequestContext.get();
        RequestContext.set(RequestContext.Principal.system(event.getCompanyId(), event.getBranchId()));
        try {
            MovementSourceKeys keys = MovementSourceKeys.forEvent(event.getUid());
            List<CogsLeg> legs = new ArrayList<>();
            for (FoodWastedPayload.LineItem line : payload.lines()) {
                ProductDto product = productService.getByUid(line.productUid());
                if (explosion.shouldExplodeAtIssue(line.productUid(), product.stockable())) {
                    for (RecipeExplosionResolver.ExplosionLine part
                            : explosion.explode(line.productUid(), line.qtyInBase())) {
                        takeOut(event, payload, productService.getById(part.productId()),
                                part.quantity().abs(), product.name(), keys, legs);
                    }
                } else if (product.stockable()) {
                    takeOut(event, payload, product, line.qtyInBase(), product.name(), keys, legs);
                }
            }
            glPoster.postFoodWasteInNewTx(event.getCompanyId(), event.getBranchId(),
                    calendar.dateOf(event.getCompanyId(), payload.voidedAt()),
                    event.getUid(), payload.orderNumber(), "TZS", legs);
        } finally {
            if (previous == null) {
                RequestContext.clear();
            } else {
                RequestContext.set(previous);
            }
        }
        guard.markProcessed(CONSUMER, event.getUid());
    }

    private void takeOut(DomainEvent event, FoodWastedPayload payload, ProductDto product,
                         BigDecimal asked, String dishName, MovementSourceKeys keys,
                         List<CogsLeg> legs) {
        String key = keys.nextFor(product.id());
        BigDecimal quantity = asked.setScale(QTY_SCALE, RoundingMode.HALF_UP);
        if (quantity.signum() == 0 || posting.alreadyPosted(key, product.id())) {
            return;
        }
        if (product.serialTracked()) {
            log.warn("FoodWasteStockHandler: productId={} is tracked by serial number — not taken out "
                    + "for order {}", product.id(), payload.orderNumber());
            return;
        }
        BigDecimal value = valuation.costIssue(event.getCompanyId(), event.getBranchId(),
                product.id(), quantity);
        posting.post(event.getCompanyId(), event.getBranchId(), product.id(), quantity.negate(),
                MovementType.ADJUSTMENT, key, DOC_TYPE, payload.orderUid(),
                AdjustmentReason.WASTE.name(), note(payload, dishName), payload.voidedAt(),
                payload.voidedBy(),
                value == null ? null : value.divide(quantity, 4, RoundingMode.HALF_UP),
                value == null ? null : value.negate());
        if (value == null) {
            log.warn("FoodWasteStockHandler: no cost for productId={} on order {} — quantity only",
                    product.id(), payload.orderNumber());
        } else if (value.signum() > 0) {
            legs.add(new CogsLeg(product.id(), product.code() != null ? product.code()
                    : product.name(), value));
        }
    }

    private static String note(FoodWastedPayload payload, String dishName) {
        String text = dishName + " voided after it was made, order " + payload.orderNumber()
                + (payload.reason() == null ? "" : ": " + payload.reason());
        return text.length() > NOTE_MAX ? text.substring(0, NOTE_MAX) : text;
    }

    private FoodWastedPayload deserialise(String json) {
        try {
            return objectMapper.readValue(json, FoodWastedPayload.class);
        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    "Cannot deserialise FoodWastedPayload: " + ex.getMessage(), ex);
        }
    }
}
