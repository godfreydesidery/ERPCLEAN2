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
     * exception now has an average cost, books DR COGS / CR Inventory at that cost, then lowers
     * the stock value by the same amount (the original issue could not). Refused while any
     * product is still uncosted. The GL post goes first: if it is swallowed nothing was changed
     * and the exception stays open; the exception service's journal-count check makes a
     * repeated click after success a no-op.
     */
    private String repostUncosted(GlPostingRetry r, String currency) {
        List<UncostedLeg> uncosted = list(r.args(), "uncosted", UncostedLeg.class);
        List<CogsLeg> legs = new ArrayList<>();
        List<String> stillUncosted = new ArrayList<>();
        for (UncostedLeg u : uncosted) {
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
        String entryUid = poster.postCogsInNewTx(r.companyId(), r.branchId(), r.postingDate(),
                r.sourceRef(), r.documentNumber(), currency, legs);
        if (entryUid != null) {
            for (int i = 0; i < uncosted.size(); i++) {
                valuation.costIssue(r.companyId(), r.branchId(), uncosted.get(i).productId(),
                        uncosted.get(i).qty());
            }
        }
        return entryUid;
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
        Runnable write = "SERIAL".equals(text(a, "type"))
                ? () -> serials.record(r.companyId(), r.branchId(), locationId, productId,
                        text(a, "serialNumber"), r.sourceRef(), null)
                : () -> batches.receiveQty(r.companyId(), r.branchId(), locationId, productId,
                        text(a, "lotNumber"),
                        mapper.convertValue(a.path("manufactureDate"), java.time.LocalDate.class),
                        mapper.convertValue(a.path("expiryDate"), java.time.LocalDate.class),
                        decimal(a, "qty"), null);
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
