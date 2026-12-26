package com.erp.modules.stock.service;

import com.erp.modules.gl.domain.dto.GlPostingRetry;
import com.erp.modules.gl.domain.enums.GlPostingFailureKind;
import com.erp.modules.gl.service.GlPostingRetryHandler;
import com.erp.modules.stock.service.InventoryGlPoster.CogsLeg;
import com.erp.modules.stock.service.InventoryGlPoster.ProjectCogsLeg;
import com.erp.modules.stock.service.InventoryGlPoster.ReceiptLeg;
import com.erp.modules.stock.service.InventoryGlPoster.UncostedLeg;
import com.erp.platform.common.api.ConflictException;
import java.math.RoundingMode;
import java.util.ArrayList;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Re-posts the inventory GL legs whose automatic posting failed (ACC-02) by re-invoking the very
 * {@link InventoryGlPoster} method that failed, with the arguments it recorded. Not transactional
 * on purpose: each poster method runs in its own REQUIRES_NEW transaction (see
 * {@link GlPostingRetryHandler}).
 */
@Component
public class InventoryGlRetryHandler implements GlPostingRetryHandler {

    private static final Set<GlPostingFailureKind> KINDS = EnumSet.of(
            GlPostingFailureKind.STOCK_RECEIPT,
            GlPostingFailureKind.SALE_COGS,
            GlPostingFailureKind.FOOD_WASTE,
            GlPostingFailureKind.UNCOSTED_ISSUE,
            GlPostingFailureKind.UNVALUED_INCREASE,
            GlPostingFailureKind.TRACKING_WRITE,
            GlPostingFailureKind.PROJECT_COGS,
            GlPostingFailureKind.STOCK_RECEIPT_REVERSAL,
            GlPostingFailureKind.SALE_COGS_REVERSAL,
            GlPostingFailureKind.LANDED_COST,
            GlPostingFailureKind.PURCHASE_RETURN);

    private final InventoryGlPoster poster;
    private final ObjectMapper mapper;
    private final InventoryValuationService valuation;

    private final StockBatchService batches;
    private final StockSerialService serials;
    private final TrackingWriteIsolator isolator;

    public InventoryGlRetryHandler(InventoryGlPoster poster, ObjectMapper mapper,
                                  InventoryValuationService valuation) {
        this(poster, mapper, valuation, null, null, null);
    }

    @Autowired
    public InventoryGlRetryHandler(InventoryGlPoster poster, ObjectMapper mapper,
                                  InventoryValuationService valuation,
                                  StockBatchService batches, StockSerialService serials,
                                  TrackingWriteIsolator isolator) {
        this.isolator = isolator;
        this.batches = batches;
        this.serials = serials;
        this.valuation = valuation;
        this.poster = poster;
        this.mapper = mapper;
    }

    @Override
    public boolean supports(GlPostingFailureKind kind) {
        return KINDS.contains(kind);
    }

    @Override
    public String repost(GlPostingRetry r) {
        JsonNode a = r.args();
        String currency = text(a, "currency");
        return switch (r.kind()) {
            case STOCK_RECEIPT -> poster.postReceiptInNewTx(r.companyId(), r.branchId(),
                    r.postingDate(), r.sourceRef(), r.documentNumber(), currency,
                    list(a, ReceiptLeg.class));
            case SALE_COGS -> a.path("uncosted").isArray() && !a.path("uncosted").isEmpty()
                    ? repostUncosted(r, currency)
                    : poster.postCogsInNewTx(r.companyId(), r.branchId(),
                            r.postingDate(), r.sourceRef(), r.documentNumber(), currency,
                            list(a, CogsLeg.class));
            case FOOD_WASTE -> poster.postFoodWasteInNewTx(r.companyId(), r.branchId(),
                    r.postingDate(), r.sourceRef(), r.documentNumber(), currency,
                    list(a, CogsLeg.class));
            case UNCOSTED_ISSUE -> repostUncosted(r, currency);
            case UNVALUED_INCREASE -> valuation.valueUnvaluedIncrease(r.companyId(),
                    text(a, "stockOnHandUid"), decimal(a, "qty"),
                    a.path("opening").asBoolean(false), text(a, "movementUid"),
                    r.postingDate(), text(a, "productCode"));
            case TRACKING_WRITE -> repostTracking(r);
            case PROJECT_COGS -> poster.postCogsForProjectInNewTx(r.companyId(), r.branchId(),
                    r.postingDate(), r.sourceRef(), r.documentNumber(), currency,
                    longValue(a, "projectId"), longValue(a, "projectTaskId"),
                    list(a, ProjectCogsLeg.class));
            case STOCK_RECEIPT_REVERSAL -> poster.postReceiptReversalInNewTx(r.companyId(),
                    r.branchId(), r.postingDate(), r.sourceRef(), r.documentNumber(), currency,
                    decimal(a, "value"));
            case SALE_COGS_REVERSAL -> poster.postSaleReversalInNewTx(r.companyId(),
                    r.branchId(), r.postingDate(), r.sourceRef(), r.documentNumber(), currency,
                    decimal(a, "value"));
            case LANDED_COST -> poster.postLandedCostInNewTx(r.companyId(), r.branchId(),
                    r.postingDate(), r.sourceRef(), r.documentNumber(), currency,
                    decimal(a, "value"));
            case PURCHASE_RETURN -> poster.postPurchaseReturnInNewTx(r.companyId(), r.branchId(),
                    r.postingDate(), r.sourceRef(), r.documentNumber(), currency,
                    decimal(a, "value"));
            default -> throw new IllegalArgumentException(
                    "This posting cannot be re-posted from the stock ledger.");
        };
    }

    /**
     * G-11 re-post of a sale/delivery whose stock left with no cost: once every product on the
     * exception now has an average cost, books the missing cost of sales as a catch-up journal
     * per product - DR COGS / CR Inventory at that cost, under the source ref
     * {@link InventoryGlPoster#uncostedCatchUpRef} (NOT the document's own COGS ref, which the
     * by-source idempotency guard would answer with the document's original journal, posting
     * nothing). Refused while any product is still uncosted.
     *
     * <p>The stock value is deliberately NOT lowered here. Whatever gave the product its cost (a
     * receipt onto the negative balance, an opening valuation) set {@code on_hand_value} to the
     * CURRENT quantity x cost, which is already net of the quantity the sale issued, so lowering it
     * again by that quantity double-counted the issue and put stock value below the GL (shown by
     * {@code InventoryValuationServiceIT}). The books were short only in the GL (no COGS, inventory
     * overstated); this journal closes exactly that gap. A void of the sale restores the stock
     * value of the catch-up (see {@code SaleReversalStockHandler}). Idempotent by the per-product
     * source ref, so a retry after a rolled-back attempt reuses the committed journal.
     */
    private String repostUncosted(GlPostingRetry r, String currency) {
        // One leg per product (a document may carry the same product on several lines).
        java.util.Map<Long, UncostedLeg> byProduct = new java.util.LinkedHashMap<>();
        for (UncostedLeg u : list(r.args(), "uncosted", UncostedLeg.class)) {
            byProduct.merge(u.productId(), u, (x, y) ->
                    new UncostedLeg(x.productId(), x.productCode(), x.qty().add(y.qty())));
        }
        List<CogsLeg> legs = new ArrayList<>();
        List<String> stillUncosted = new ArrayList<>();
        for (UncostedLeg u : byProduct.values()) {
            BigDecimal avg = valuation.currentAvgCost(r.companyId(), u.productId());
            if (avg == null || avg.signum() <= 0) {
                stillUncosted.add(u.productCode());
            } else {
                legs.add(new CogsLeg(u.productId(), u.productCode(),
                        u.qty().multiply(avg).setScale(4, RoundingMode.HALF_UP)));
            }
        }
        if (!stillUncosted.isEmpty()) {
            throw new ConflictException("No cost is set yet for " + String.join(", ", stillUncosted)
                    + ". Set the product's cost or receive stock with a cost, then re-post.");
        }
        String lastEntryUid = null;
        for (CogsLeg leg : legs) {
            String entryUid = poster.postUncostedCatchUpInNewTx(r.companyId(), r.branchId(),
                    r.postingDate(), r.sourceRef(), r.documentNumber(), currency, leg,
                    byProduct.get(leg.productId()).qty());
            if (entryUid == null) {
                return null;   // swallowed: nothing in stock changed, the exception stays open
            }
            lastEntryUid = entryUid;
        }
        return lastEntryUid;
    }

    /**
     * G-12 re-post of a lot / serial write of a goods receipt that failed (nothing was written -
     * the failed attempt rolled back to its savepoint). Repeats just that write; a failure
     * propagates and leaves the exception open. There is no journal: the marker returned only
     * tells the exceptions service the re-post succeeded.
     */
    private String repostTracking(GlPostingRetry r) {
        JsonNode a = r.args();
        if (batches == null || serials == null || isolator == null) {
            throw new ConflictException("This posting exception cannot be re-posted automatically.");
        }
        Long locationId = longValue(a, "locationId");
        Long productId = longValue(a, "productId");
        Runnable write = text(a, "op") != null
                ? () -> SoldSerialStockWriter.apply(serials, text(a, "op"), r.companyId(),
                        r.branchId(), productId, text(a, "serialNumber"), r.sourceRef())
                : "SERIAL".equals(text(a, "type"))
                ? () -> serials.record(r.companyId(), r.branchId(), locationId, productId,
                        text(a, "serialNumber"), r.sourceRef(), null)
                : () -> batches.receiveQty(r.companyId(), r.branchId(), locationId, productId,
                        text(a, "lotNumber"),
                        mapper.convertValue(a.path("manufactureDate"), java.time.LocalDate.class),
                        mapper.convertValue(a.path("expiryDate"), java.time.LocalDate.class),
                        decimal(a, "qty"), null, text(a, "movementUid"));
        // Same marker as the receipt handler: if the write actually landed (the receipt event was
        // retried after the exception was listed) the re-post resolves without writing it twice.
        isolator.writeOnce(text(a, "idempotencyKey"), write);
        return "TRACKING-WRITTEN";
    }

    private <T> List<T> list(JsonNode args, String field, Class<T> type) {
        JsonNode node = args.path(field);
        if (!node.isArray()) {
            return List.of();
        }
        return mapper.convertValue(node,
                mapper.getTypeFactory().constructCollectionType(List.class, type));
    }

    private <T> List<T> list(JsonNode args, Class<T> type) {
        JsonNode legs = args.path("legs");
        if (!legs.isArray()) {
            return List.of();
        }
        return mapper.convertValue(legs,
                mapper.getTypeFactory().constructCollectionType(List.class, type));
    }

    private static String text(JsonNode args, String key) {
        JsonNode n = args.path(key);
        return n.isMissingNode() || n.isNull() ? null : n.asText();
    }

    private static Long longValue(JsonNode args, String key) {
        String s = text(args, key);
        return s == null || s.isBlank() ? null : Long.valueOf(s);
    }

    private static BigDecimal decimal(JsonNode args, String key) {
        JsonNode n = args.path(key);
        if (n.isNumber()) {
            return n.decimalValue();
        }
        String s = text(args, key);
        return s == null || s.isBlank() ? null : new BigDecimal(s);
    }
}
