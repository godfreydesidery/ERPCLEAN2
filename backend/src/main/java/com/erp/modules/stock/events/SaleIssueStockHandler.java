package com.erp.modules.stock.events;

import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.sales.domain.dto.SaleFinalisedPayload;
import com.erp.modules.stock.domain.enums.MovementType;
import com.erp.modules.stock.service.InventoryGlPoster;
import com.erp.modules.stock.service.InventoryGlPoster.CogsLeg;
import com.erp.modules.stock.service.InventoryGlPoster.UncostedLeg;
import com.erp.modules.stock.service.InventoryValuationService;
import com.erp.modules.stock.service.RecipeExplosionResolver;
import com.erp.modules.stock.service.RecipeUse;
import com.erp.modules.stock.service.SoldSerialStockWriter;
import com.erp.modules.stock.service.StockPostingService;
import com.erp.modules.stock.service.StockReservationService;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventHandler;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.IdempotencyGuard;
import com.erp.platform.security.RequestContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumes {@code SALE.FINALISED} — deducts stock for each line, with recipe explosion (ADR-0010 D-5/D-8).
 *
 * <p>For each line in the payload:
 * <ul>
 *   <li>Simple stockable product → post one SALE_ISSUE (−qtyInBase).</li>
 *   <li>Composed product (has product_components) → explode to stockable components (D-8);
 *       post SALE_ISSUE for each stockable component; skip non-stockable ones.</li>
 *   <li>Non-stockable, non-composed → skip and record (INFO log; no movement row).</li>
 * </ul>
 *
 * <p>ADR-0020: after each qty movement, calls {@link InventoryValuationService#costIssue} to
 * debit {@code on_hand_value} at current avg; posts DR COGS (5100) / CR INVENTORY (1300) via
 * {@link InventoryGlPoster#postCogsInNewTx} (REQUIRES_NEW — a GL anomaly never poisons the
 * dispatch TX). If avg_cost is NULL for a product (no prior receipt), COGS leg is skipped with
 * a WARN log; quantity still moves (D-2 edge note).
 *
 * <p>Idempotency: checked via {@link IdempotencyGuard} (primary, ADR-0009 D-6a) + DB backstop
 * {@code uq_stock_movement_source_event (source_event_uid, product_id)} (secondary, D-6b). The
 * backstop key is allocated <em>per posting</em> by {@link MovementSourceKeys}, not per event: with
 * one key for the whole invoice, a second line of the same product looked like a redelivery of the
 * first and was dropped — the customer was charged for 3 + 4 and COGS posted for 7 while stock fell
 * by 3.
 *
 * <p>Reservation lifecycle: {@code NegativeStockGuard} claims the quantity on
 * {@code stock_on_hand.reserved_qty} when the invoice finalises, because the deduction below does
 * not happen until this handler runs. Each simple line releases its own claim in the same
 * transaction that posts the movement.
 */
@Component
public class SaleIssueStockHandler implements DomainEventHandler {

    private static final Logger log = LoggerFactory.getLogger(SaleIssueStockHandler.class);

    /** Consumer name for the processed_events dedup marker (ADR-0010 D-6). */
    static final String CONSUMER = "STOCK.SALE_ISSUE";

    /** Source document type written on each movement (D-5). */
    private static final String DOC_TYPE = "SALES_INVOICE";

    private final IdempotencyGuard           guard;
    private final StockPostingService        posting;
    private final ProductService             productService;
    private final RecipeExplosionResolver    explosion;
    private final InventoryValuationService  valuation;
    private final InventoryGlPoster          glPoster;
    private final StockReservationService    reservations;
    private final ObjectMapper               objectMapper;
    private final CompanyCalendar calendar;

    /** ADR-0078: takes the IMEI / serial numbers named on the document out of, or into, stock. */
    private final SoldSerialStockWriter soldSerials;

    public SaleIssueStockHandler(IdempotencyGuard guard,
                                  StockPostingService posting,
                                  ProductService productService,
                                  RecipeExplosionResolver explosion,
                                  InventoryValuationService valuation,
                                  InventoryGlPoster glPoster,
                                  StockReservationService reservations,
                                  ObjectMapper objectMapper,
                                  CompanyCalendar calendar,
                                 SoldSerialStockWriter soldSerials) {
        this.soldSerials    = soldSerials;
        this.guard          = guard;
        this.posting        = posting;
        this.productService = productService;
        this.explosion      = explosion;
        this.valuation      = valuation;
        this.glPoster       = glPoster;
        this.reservations   = reservations;
        this.objectMapper   = objectMapper;
        this.calendar       = calendar;
    }

    @Override
    public String eventType() {
        return DomainEventType.SALE_FINALISED;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(DomainEvent event) {
        if (guard.alreadyProcessed(CONSUMER, event.getUid())) {
            log.debug("SaleIssueStockHandler: event uid={} already processed — skipping", event.getUid());
            return;
        }

        SaleFinalisedPayload payload = deserialise(event.getPayload());

        // ADR-0021 D-6 (belt-and-braces seam guard): SO-sourced invoices carry issuesStock=false
        // because the delivery already issued stock via DELIVERY.CONFIRMED → DeliveryIssueStockHandler.
        // Dedup-mark and return immediately — no stock work for revenue-only invoices.
        if (!payload.issuesStock()) {
            log.info("SaleIssueStockHandler: skipping stock issue for SO-sourced invoice uid={} " +
                             "(issuesStock=false, ADR-0021 D-6)", payload.invoiceUid());
            guard.markProcessed(CONSUMER, event.getUid());
            return;
        }

        RequestContext.Principal previous = RequestContext.get();
        RequestContext.set(RequestContext.Principal.system(event.getCompanyId(), event.getBranchId()));
        try {
            List<CogsLeg> cogsLegs = new ArrayList<>();
            List<UncostedLeg> uncosted = new ArrayList<>();
            MovementSourceKeys keys = MovementSourceKeys.forEvent(event.getUid());

            int lineNo = 0;
            for (SaleFinalisedPayload.LineItem line : payload.lines()) {
                processLine(event, payload, line, ++lineNo, cogsLegs, uncosted, keys);
            }

            LocalDate postingDate = calendar.dateOf(event.getCompanyId(), payload.finalisedAt());
            // One COGS journal per SALE.FINALISED event (one per invoice), all components combined.
            if (!cogsLegs.isEmpty()) {
                String glEntryUid = glPoster.postCogsInNewTx(
                        event.getCompanyId(), event.getBranchId(), postingDate,
                        payload.invoiceUid(), payload.invoiceNumber(), "TZS", cogsLegs);
                if (glEntryUid == null) {
                    log.warn("SaleIssueStockHandler: COGS GL post returned null for invoice uid={} " +
                                     "— GL not configured or period closed (qty still moved)",
                            payload.invoiceUid());
                }
            }
            // G-11: stock that left with no average cost — the sale stands, but the missing cost
            // of sales is listed on GL Posting Exceptions (recorded AFTER the COGS journal so the
            // exception's journal count is accurate for a mixed invoice).
            glPoster.flagUncostedIssue(event.getCompanyId(), event.getBranchId(), postingDate,
                    payload.invoiceUid(), payload.invoiceNumber(), "TZS", uncosted);

            for (SaleFinalisedPayload.LineItem line : payload.lines()) {
                if (line.serialNumbers() != null && !line.serialNumbers().isEmpty()) {
                    soldSerials.issue(new SoldSerialStockWriter.Source(event.getUid(),
                                    event.getCompanyId(), event.getBranchId(), postingDate,
                                    payload.invoiceUid(), payload.invoiceNumber()),
                            line.productId(), line.serialNumbers());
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

    private void processLine(DomainEvent event, SaleFinalisedPayload payload,
                              SaleFinalisedPayload.LineItem line, int lineNo,
                              List<CogsLeg> cogsLegs, List<UncostedLeg> uncosted,
                              MovementSourceKeys keys) {
        ProductDto product = productService.getByUid(line.productUid());
        // ADR-0085 B-3: the movements name the dish and how many were sold, so a return can put
        // back exactly what this sale took, whatever the recipe says by then.
        RecipeUse use = new RecipeUse(line.productId(), lineNo, line.qtyInBase());

        // ADR-0058: explode into components ONLY for a point-of-sale kit recipe (product_components,
        // ADR-0010 D-8) or a NON-stockable phantom assembled via a manufacturing BOM (ADR-0026 D-7).
        // A STOCKABLE finished good whose only recipe is a manufacturing BOM is make-to-stock and is
        // issued as itself: its BOM is a PRODUCTION recipe, already consumed by the work order that
        // received it into stock. Re-exploding it at sale decremented the components a second time and
        // left the finished good's own on-hand untouched (the reported defect).
        if (explosion.shouldExplodeAtIssue(line.productUid(), product.stockable())) {
            List<RecipeExplosionResolver.ExplosionLine> components =
                    explosion.explode(line.productUid(), line.qtyInBase());
            if (components.isEmpty()) {
                log.info("SaleIssueStockHandler: composed product uid={} has no stockable components; " +
                                "no SALE_ISSUE posted for invoice uid={}",
                        line.productUid(), payload.invoiceUid());
            }
            for (RecipeExplosionResolver.ExplosionLine comp : components) {
                processComponent(event, payload, comp, use.note(product.name()), cogsLegs, uncosted,
                        keys);
            }
        } else if (!product.stockable()) {
            log.info("SaleIssueStockHandler: skipping non-stockable product uid={} name='{}' " +
                            "on invoice uid={} (BR-STOCK-02, D-3)",
                    line.productUid(), product.name(), payload.invoiceUid());
        } else {
            processSimpleLine(event, payload, line, product,
                    product.madeInBatches() ? use.itselfNote(product.name()) : null,
                    cogsLegs, uncosted, keys);
        }
    }

    /**
     * Issues one exploded BOM component and accumulates a COGS leg.
     * FIX G: skips if issuedMagnitude is zero (guards the unit-cost divide).
     */
    private void processComponent(DomainEvent event, SaleFinalisedPayload payload,
                                   RecipeExplosionResolver.ExplosionLine comp, String note,
                                   List<CogsLeg> cogsLegs, List<UncostedLeg> uncosted, MovementSourceKeys keys) {
        // Allocate the key unconditionally, before any early return, so a component that is skipped
        // still consumes its slot and every later posting of the same product keeps a stable key.
        String sourceKey = keys.nextFor(comp.productId());

        // quantity() is already negated by the resolver (component going out)
        BigDecimal issuedMagnitude = comp.quantity().abs();
        // FIX G: guard zero magnitude — unit-cost re-derivation divides by issuedMagnitude
        if (issuedMagnitude.compareTo(BigDecimal.ZERO) == 0) {
            log.warn("SaleIssueStockHandler: zero issuedMagnitude for component " +
                             "productId={} on invoice uid={} — COGS leg skipped (FIX G)",
                    comp.productId(), payload.invoiceUid());
            return;
        }

        // Redelivery check BEFORE costIssue: costIssue mutates and saves on_hand_value immediately,
        // whereas post() would silently no-op on an already-applied key — value would move while
        // quantity stood still. Skip the component whole.
        if (posting.alreadyPosted(sourceKey, comp.productId())) {
            log.debug("SaleIssueStockHandler: component productId={} on invoice uid={} already " +
                            "posted for this event — skipping (idempotent redelivery)",
                    comp.productId(), payload.invoiceUid());
            return;
        }

        BigDecimal issuedValue = valuation.costIssue(
                event.getCompanyId(), event.getBranchId(), comp.productId(), issuedMagnitude);

        posting.post(
                event.getCompanyId(), event.getBranchId(), comp.productId(),
                comp.quantity(),
                MovementType.SALE_ISSUE,
                sourceKey,
                DOC_TYPE, payload.invoiceUid(),
                null, note,
                payload.finalisedAt(),
                null,
                issuedValue != null ? issuedValue.divide(issuedMagnitude,
                        4, java.math.RoundingMode.HALF_UP) : null,
                issuedValue);

        if (issuedValue == null) {
            log.warn("SaleIssueStockHandler: avg_cost not established for component " +
                             "productId={} on invoice uid={} — COGS leg skipped (D-2 edge)",
                    comp.productId(), payload.invoiceUid());
            uncosted.add(new UncostedLeg(comp.productId(), codeOf(comp.productId()), issuedMagnitude));
        } else {
            // comp.productUid() not available from ExplosionLine; use productId as fallback code.
            cogsLegs.add(new CogsLeg(comp.productId(), comp.productId().toString(), issuedValue));
        }
    }

    /**
     * Issues one simple stockable line and accumulates a COGS leg.
     * FIX G: zero-qty guard delegated to {@link InventoryValuationService#costIssue}.
     */
    private void processSimpleLine(DomainEvent event, SaleFinalisedPayload payload,
                                    SaleFinalisedPayload.LineItem line, ProductDto product, String note,
                                    List<CogsLeg> cogsLegs, List<UncostedLeg> uncosted, MovementSourceKeys keys) {
        // One key per LINE, not per event — two lines of the same product are two real issues.
        String sourceKey = keys.nextFor(line.productId());

        // Redelivery check BEFORE costIssue: costIssue mutates and saves on_hand_value immediately,
        // whereas post() would silently no-op on an already-applied key. Probing first keeps value
        // and quantity moving together (or not at all).
        if (posting.alreadyPosted(sourceKey, line.productId())) {
            log.debug("SaleIssueStockHandler: line for product uid={} on invoice uid={} already " +
                            "posted for this event — skipping (idempotent redelivery)",
                    line.productUid(), payload.invoiceUid());
            return;
        }

        BigDecimal issuedQty = line.qtyInBase();
        BigDecimal issuedValue = valuation.costIssue(
                event.getCompanyId(), event.getBranchId(), line.productId(), issuedQty);

        // Unit-cost re-derivation: guard zero qty to avoid ArithmeticException (FIX G).
        BigDecimal unitCost = null;
        if (issuedValue != null && issuedQty.compareTo(BigDecimal.ZERO) != 0) {
            unitCost = issuedValue.divide(issuedQty, 4, java.math.RoundingMode.HALF_UP);
        }

        posting.post(
                event.getCompanyId(), event.getBranchId(), line.productId(),
                issuedQty.negate(),
                MovementType.SALE_ISSUE,
                sourceKey,
                DOC_TYPE, payload.invoiceUid(),
                null, note,
                payload.finalisedAt(),
                null,
                unitCost,
                issuedValue);

        // Release the claim NegativeStockGuard took at finalise, in the same transaction that posts
        // the movement — quantity falls and the claim lifts together, so no window exists in which
        // the stock is counted twice. Mirrors the guard exactly: it reserves only for lines issued
        // as themselves, which is precisely this branch (non-stockable and exploded lines are
        // skipped on both sides by the same shouldExplodeAtIssue predicate).
        reservations.applyReservationDelta(
                event.getCompanyId(), event.getBranchId(), line.productId(),
                issuedQty.negate(), null);

        if (issuedValue == null) {
            log.warn("SaleIssueStockHandler: avg_cost not established for product uid={} " +
                             "on invoice uid={} — COGS leg skipped (D-2 edge)",
                    line.productUid(), payload.invoiceUid());
            uncosted.add(new UncostedLeg(line.productId(),
                    product.code() != null ? product.code() : line.productUid(), issuedQty));
        } else {
            cogsLegs.add(new CogsLeg(line.productId(),
                    product.code() != null ? product.code() : line.productUid(),
                    issuedValue));
        }
    }

    /** Product code for an exploded component (the explosion line carries only the id). */
    private String codeOf(Long productId) {
        try {
            ProductDto p = productService.getById(productId);
            return p.code() != null ? p.code() : p.name();
        } catch (RuntimeException ex) {
            return "product " + productId;
        }
    }

    private SaleFinalisedPayload deserialise(String json) {
        try {
            return objectMapper.readValue(json, SaleFinalisedPayload.class);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Cannot deserialise SaleFinalisedPayload: " + ex.getMessage(), ex);
        }
    }
}
