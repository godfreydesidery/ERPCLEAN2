package com.erp.modules.stock.events;

import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.sales.domain.dto.PosSaleReturnedPayload;
import com.erp.modules.sales.domain.enums.PosReturnDisposition;
import com.erp.modules.stock.domain.entity.StockMovement;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.domain.enums.MovementType;
import com.erp.modules.stock.repository.StockMovementRepository;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.modules.stock.service.InventoryGlPoster;
import com.erp.modules.stock.service.InventoryValuationService;
import com.erp.modules.stock.service.LocationResolver;
import com.erp.modules.stock.service.RecipeExplosionResolver;
import com.erp.modules.stock.service.RecipeUse;
import com.erp.modules.stock.service.SoldSerialStockWriter;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumes {@code POS.SALE.RETURNED} — puts the returned goods of a POS item return back into stock
 * at their ORIGINAL issue cost (ADR-0072).
 *
 * <p>Mirrors {@link SaleReversalStockHandler} (whole-sale void) and {@link DeliveryReturnStockHandler}
 * (partial return): a positive {@code SALE_REVERSAL} movement per stockable product,
 * {@link InventoryValuationService#reverseIssue} to restore {@code on_hand_value}, and one
 * Dr INVENTORY / Cr COGS journal for the whole return via {@link InventoryGlPoster}.
 *
 * <h2>Which cost</h2>
 * The invoice's own {@code SALE_ISSUE} movements are the record of what was issued and at what cost.
 * A movement is not tied to one invoice line (two lines of one product are two movements, a kit sale
 * issues its components), so the cost per base unit of each product is the invoice's total issued value
 * of that product over its total issued quantity — identical across lines, because an issue never moves
 * the average cost. The returned quantity is valued at that unit cost (4 dp, HALF_UP), the same
 * pro-rating the credit-note path uses. A product with no issue movement on the invoice (non-stockable,
 * or a sale that never issued stock) is skipped with a WARN; one whose issue carried no value moves
 * quantity only, exactly as the void handler does.
 *
 * <h2>Kits and recipes</h2>
 * The sale's own movements say which dish used each ingredient and how many were sold ({@link
 * RecipeUse}), so the return puts back that share of what the sale took. The recipe, its yields and
 * "made in batches" may all have changed since; none of them is read again (ADR-0085 B-3).
 *
 * <p>A sale from before that note existed is worked out from the current recipe, as it always was,
 * with nothing lost in trimming, because no yield could be set when it was sold. A component the
 * invoice never issued is skipped with a WARN.
 *
 * <p>Idempotency: {@link IdempotencyGuard} consumer {@code STOCK.POS_SALE_RETURN}, the per-posting
 * source keys of {@link MovementSourceKeys}, and the {@code uq_stock_movement_source_event} backstop.
 */
@Component
public class PosSaleReturnStockHandler implements DomainEventHandler {

    private static final Logger log = LoggerFactory.getLogger(PosSaleReturnStockHandler.class);

    static final String CONSUMER = "STOCK.POS_SALE_RETURN";
    private static final String DOC_TYPE = "POS_SALE_RETURN";
    private static final int QTY_SCALE = 6;

    private final IdempotencyGuard          guard;
    private final StockPostingService       posting;
    private final StockMovementRepository   movementRepository;
    private final ProductService            productService;
    private final RecipeExplosionResolver   explosion;
    private final InventoryValuationService valuation;
    private final InventoryGlPoster         glPoster;
    private final ObjectMapper              objectMapper;
    private final CompanyCalendar           calendar;
    private final LocationResolver          locations;
    private final StockOnHandRepository     onHands;

    /** ADR-0078: takes the IMEI / serial numbers named on the document out of, or into, stock. */
    private final SoldSerialStockWriter soldSerials;

    public PosSaleReturnStockHandler(IdempotencyGuard guard,
                                     StockPostingService posting,
                                     StockMovementRepository movementRepository,
                                     ProductService productService,
                                     RecipeExplosionResolver explosion,
                                     InventoryValuationService valuation,
                                     InventoryGlPoster glPoster,
                                     ObjectMapper objectMapper,
                                     CompanyCalendar calendar,
                                     LocationResolver locations,
                                     StockOnHandRepository onHands,
                                     SoldSerialStockWriter soldSerials) {
        this.soldSerials    = soldSerials;
        this.guard              = guard;
        this.posting            = posting;
        this.movementRepository = movementRepository;
        this.productService     = productService;
        this.explosion          = explosion;
        this.valuation          = valuation;
        this.glPoster           = glPoster;
        this.objectMapper       = objectMapper;
        this.calendar           = calendar;
        this.locations          = locations;
        this.onHands            = onHands;
    }

    @Override
    public String eventType() {
        return DomainEventType.POS_SALE_RETURNED;
    }

    /** What the invoice issued of one product: total base quantity and total cost (null = unknown). */
    private record Issued(BigDecimal qty, BigDecimal value) {
        BigDecimal unitCost() {
            if (value == null || qty.signum() == 0) {
                return null;
            }
            return value.divide(qty, 4, RoundingMode.HALF_UP);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(DomainEvent event) {
        if (guard.alreadyProcessed(CONSUMER, event.getUid())) {
            log.debug("PosSaleReturnStockHandler: event uid={} already processed — skipping",
                    event.getUid());
            return;
        }

        PosSaleReturnedPayload payload = deserialise(event.getPayload());

        List<StockMovement> issuedMovements = movementRepository
                .findBySourceDocumentUidAndMovementType(payload.invoiceUid(), MovementType.SALE_ISSUE);
        Map<Long, Issued> issued = new HashMap<>();
        for (StockMovement m : issuedMovements) {
            issued.merge(m.getProductId(),
                    new Issued(m.getQuantity().abs(), m.getValueAmount()),
                    (a, b) -> new Issued(a.qty().add(b.qty()),
                            a.value() == null || b.value() == null ? null : a.value().add(b.value())));
        }

        Map<Long, DishUse> dishes = dishesOf(issuedMovements);

        RequestContext.Principal previous = RequestContext.get();
        RequestContext.set(RequestContext.Principal.system(event.getCompanyId(), event.getBranchId()));
        try {
            BigDecimal totalValue = BigDecimal.ZERO;
            Keys keys = new Keys(MovementSourceKeys.forEvent(event.getUid()),
                    MovementSourceKeys.forLeg(event.getUid(), 'Q'),
                    MovementSourceKeys.forLeg(event.getUid(), 'q'));

            int lineNo = 0;
            for (PosSaleReturnedPayload.LineItem line : payload.lines()) {
                lineNo++;
                ProductDto product = productService.getByUid(line.productUid());
                boolean damaged = line.disposition() == PosReturnDisposition.DAMAGED;
                DishUse dish = dishes.get(line.productId());
                if (dish != null) {
                    String note = new RecipeUse(line.productId(), lineNo, line.qtyReturnedBase())
                            .note(product.name());
                    for (Map.Entry<Long, BigDecimal> used : dish.issued().entrySet()) {
                        BigDecimal back = used.getValue().multiply(line.qtyReturnedBase())
                                .divide(dish.sold(), QTY_SCALE, RoundingMode.HALF_UP);
                        totalValue = totalValue.add(putBack(event, payload, used.getKey(), back,
                                note, issued, keys, damaged));
                    }
                    continue;
                }
                List<RecipeExplosionResolver.ExplosionLine> parts =
                        explosion.hasIssueRecipe(line.productUid(), product.stockable())
                                ? explosion.explodeWithoutYield(line.productUid(),
                                        line.qtyReturnedBase())
                                : null;
                // The recipe was added after the sale: the item itself left stock then.
                boolean soldAsItself = parts != null && issued.containsKey(line.productId())
                        && parts.stream().noneMatch(c -> issued.containsKey(c.productId()));
                if (parts != null && !soldAsItself) {
                    for (RecipeExplosionResolver.ExplosionLine c : parts) {
                        totalValue = totalValue.add(putBack(event, payload, c.productId(),
                                c.quantity().abs(), null, issued, keys, damaged));
                    }
                } else if (!product.stockable()) {
                    log.info("PosSaleReturnStockHandler: non-stockable product uid={} on return uid={}"
                            + " — nothing to put back", line.productUid(), payload.returnUid());
                } else {
                    totalValue = totalValue.add(putBack(event, payload, line.productId(),
                            line.qtyReturnedBase(), null, issued, keys, damaged));
                }
            }

            if (totalValue.signum() > 0) {
                String glEntryUid = glPoster.postSaleReversalInNewTx(
                        event.getCompanyId(), event.getBranchId(),
                        calendar.dateOf(event.getCompanyId(), payload.returnedAt()),
                        payload.returnUid(), payload.returnNumber(), "TZS", totalValue);
                if (glEntryUid == null) {
                    log.warn("PosSaleReturnStockHandler: COGS-reversal GL post returned null for "
                            + "return uid={} — GL not configured or period closed (qty still back)",
                            payload.returnUid());
                }
            }

            for (PosSaleReturnedPayload.LineItem line : payload.lines()) {
                if (line.serialNumbers() != null && !line.serialNumbers().isEmpty()) {
                    var source = new SoldSerialStockWriter.Source(event.getUid(),
                            event.getCompanyId(), event.getBranchId(),
                            calendar.dateOf(event.getCompanyId(), payload.returnedAt()),
                            payload.returnUid(), payload.returnNumber());
                    // A damaged unit follows its stock to quarantine, so it can never be sold.
                    if (line.disposition() == PosReturnDisposition.DAMAGED) {
                        soldSerials.quarantine(source, line.productId(), line.serialNumbers());
                    } else {
                        soldSerials.restock(source, line.productId(), line.serialNumbers());
                    }
                }
            }
        } finally {
            if (previous == null) {
                RequestContext.clear();
            } else {
                RequestContext.set(previous);
            }
        }

        guard.markProcessed(CONSUMER, event.getUid());
    }

    /** What the sale used for one dish: how many were sold, and each ingredient's total. */
    private record DishUse(BigDecimal sold, Map<Long, BigDecimal> issued) { }

    /** The dishes the sale's movements name; a dish sold on several lines is added up. */
    private static Map<Long, DishUse> dishesOf(List<StockMovement> movements) {
        Map<Long, Map<Integer, BigDecimal>> sold = new HashMap<>();
        Map<Long, Map<Long, BigDecimal>> used = new HashMap<>();
        for (StockMovement m : movements) {
            RecipeUse.parse(m.getNote()).filter(u -> u.sold().signum() > 0).ifPresent(u -> {
                // One entry per line: the line's quantity is repeated on each of its ingredients.
                sold.computeIfAbsent(u.dishId(), k -> new HashMap<>()).put(u.line(), u.sold());
                used.computeIfAbsent(u.dishId(), k -> new java.util.TreeMap<>())
                        .merge(m.getProductId(), m.getQuantity().abs(), BigDecimal::add);
            });
        }
        Map<Long, DishUse> out = new HashMap<>();
        used.forEach((dish, parts) -> out.put(dish, new DishUse(sold.get(dish).values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add), parts)));
        return out;
    }

    /** The source keys of the three postings one returned product can need. */
    private record Keys(MovementSourceKeys back, MovementSourceKeys out, MovementSourceKeys in) { }

    /**
     * Posts one SALE_REVERSAL movement and restores its value; damaged goods then move on to the
     * branch's quarantine location.
     *
     * @return the value put back (zero when none was known or the product was not issued)
     */
    private BigDecimal putBack(DomainEvent event, PosSaleReturnedPayload payload, Long productId,
                               BigDecimal qty, String note, Map<Long, Issued> issued, Keys keys,
                               boolean damaged) {
        // Allocated before any early return so a skipped posting still consumes its slot.
        String sourceKey = keys.back().nextFor(productId);
        String outKey    = keys.out().nextFor(productId);
        String inKey     = keys.in().nextFor(productId);
        if (qty == null || qty.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        Issued was = issued.get(productId);
        if (was == null) {
            log.warn("PosSaleReturnStockHandler: no SALE_ISSUE for productId={} on invoice uid={} "
                    + "(return uid={}) — nothing to put back", productId, payload.invoiceUid(),
                    payload.returnUid());
            return BigDecimal.ZERO;
        }
        // Probe before reverseIssue — it mutates on_hand_value at once, post() would no-op.
        if (posting.alreadyPosted(sourceKey, productId)) {
            return BigDecimal.ZERO;
        }

        BigDecimal unitCost = was.unitCost();
        BigDecimal value = unitCost == null ? null : unitCost.multiply(qty)
                .setScale(4, RoundingMode.HALF_UP);
        if (value != null && value.signum() > 0) {
            valuation.reverseIssue(event.getCompanyId(), event.getBranchId(), productId, value);
        } else {
            value = null;
            log.warn("PosSaleReturnStockHandler: no issue cost for productId={} on invoice uid={} — "
                    + "valuation restore skipped (qty still back)", productId, payload.invoiceUid());
        }

        posting.post(event.getCompanyId(), event.getBranchId(), productId,
                qty,                                  // positive — stock comes back IN
                MovementType.SALE_REVERSAL,
                sourceKey,
                DOC_TYPE, payload.returnUid(),
                null, note,
                payload.returnedAt(),
                null,
                unitCost,
                value);
        if (damaged) {
            moveToQuarantine(event, payload, productId, qty, outKey, inKey);
        }
        return value == null ? BigDecimal.ZERO : value;
    }

    /**
     * Damaged goods (ADR-0080): the units just put back at the default location move to quarantine,
     * where they are not for sale. Location to location inside inventory at the average cost, exactly
     * like a stock transfer, so there is no journal until someone writes the goods off.
     *
     * <p>The till refuses "damaged" when the branch has no quarantine location; one switched off in
     * the seconds since fails the event, which is retried, rather than leaving broken goods for sale.
     */
    private void moveToQuarantine(DomainEvent event, PosSaleReturnedPayload payload, Long productId,
                                  BigDecimal qty, String outKey, String inKey) {
        Long companyId = event.getCompanyId();
        Long branchId  = event.getBranchId();
        Long from = locations.defaultLocationId(companyId, branchId);
        Long to   = locations.findQuarantineLocationId(companyId, branchId)
                .orElseThrow(() -> new IllegalStateException(
                        "This branch has no active quarantine location for its damaged returns."));

        BigDecimal avgCost = onHands.findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                companyId, branchId, from, productId).map(StockOnHand::getAvgCost).orElse(null);
        BigDecimal value = avgCost == null ? null
                : avgCost.multiply(qty).setScale(4, RoundingMode.HALF_UP);

        posting.post(companyId, branchId, from, productId, qty.negate(), MovementType.TRANSFER_OUT,
                outKey, DOC_TYPE, payload.returnUid(), null, null, payload.returnedAt(), null,
                avgCost, value == null ? null : value.negate());
        posting.post(companyId, branchId, to, productId, qty, MovementType.TRANSFER_IN,
                inKey, DOC_TYPE, payload.returnUid(), null, null, payload.returnedAt(), null,
                avgCost, value);
        valuation.transferCost(companyId, branchId, from, branchId, to, productId, qty);
    }

    private PosSaleReturnedPayload deserialise(String json) {
        try {
            return objectMapper.readValue(json, PosSaleReturnedPayload.class);
        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    "Cannot deserialise PosSaleReturnedPayload: " + ex.getMessage(), ex);
        }
    }
}
