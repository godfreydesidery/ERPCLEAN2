package com.erp.modules.stock.service;

import com.erp.modules.products.domain.dto.CostBasisDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.service.CostBasisService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.stock.domain.dto.AdjustStockRequest;
import com.erp.modules.stock.domain.dto.SetOpeningValuationRequest;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.domain.enums.AdjustmentReason;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.platform.bulk.BulkImportHandler;
import com.erp.platform.bulk.ColumnSpec;
import com.erp.platform.bulk.ImportContext;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportParsers;
import com.erp.platform.bulk.ImportRow;
import com.erp.platform.bulk.RowOutcome;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bulk STOCK update — one sheet that sets each product's on-hand level at the caller's <b>active
 * branch</b> to a counted quantity, mirroring the price upload (you type the new value, not a
 * delta). Stock is an append-only movement ledger, so "set the level" is expressed as an
 * ADJUSTMENT: the handler reads the live current on-hand, computes {@code delta = new − current},
 * and posts it through the existing {@link StockService#adjust} call — so every row gets the same
 * validation, negative-stock guard, moving-average valuation, GL posting, audit and outbox as a
 * hand-entered adjustment on the single screen. Products are addressed by their human code.
 *
 * <p><b>Branch scope.</b> Like the single Adjust screen, an import always targets the caller's
 * active branch (the {@code X-Branch-Uid} switch) — never a column. The upload page
 * sends the branch chosen there; the optional Branch Code column only refuses a sheet made for another. A product stocked across <b>several locations</b> in the branch cannot be set to a
 * single branch total this way (the underlying adjust posts to one location) — such a row is
 * reported as a {@code SKIP} pointing to the per-location screens, so the rest of the sheet still
 * imports.
 *
 * <p><b>Permission.</b> Gated by {@code STOCK.IMPORT} — a distinct, higher-privilege capability than
 * the single-record {@code STOCK.ADJUST} (which this handler does not additionally require): a role
 * can be granted mass import without manual adjust, or vice-versa. The optional <b>Unit Cost</b>
 * column additionally requires {@code INVENTORY.OPENING.SET}, because it posts a GL entry. The
 * reasons follow the same rules as the Adjust screen (ADR-0084 C-1).
 *
 * <p><b>Unit Cost (opening valuation).</b> An ADJUSTMENT can only carry an existing moving average
 * forward — it can never establish one. So stock first brought in through this sheet (rather than a
 * purchase order) landed with a quantity but no cost: blank on the stock report, excluded from the
 * valuation total, and posting NO cost-of-sale when sold, which overstates gross profit. Filling in
 * Unit Cost sets the one-time opening valuation through {@link InventoryValuationService#setOpeningValue}
 * (ADR-0020 D-5b) — the same ratified path as the Opening Valuation screen, GL leg included. It
 * never overwrites an existing valuation: an already-valued product is reported and left alone, so
 * a later cost change still goes through a purchase or a revaluation.
 *
 * <p><b>Download → edit → re-upload.</b> {@link #exportRows} emits one row per active, stockable
 * product with its current on-hand shown in a read-only reference column; the editable "New On-Hand
 * Qty" is left blank so a re-upload only touches the rows you fill in. A <b>blank New On-Hand Qty is
 * left unchanged</b>, and a value equal to the current level is a no-op — so you can export every
 * product, count only some, and upload the whole sheet.
 *
 * <p>For an arbitrary +/- correction with a specific reason, this same sheet works: set the New
 * On-Hand Qty to the level you want and pick the Reason (default {@link AdjustmentReason#COUNT_CORRECTION}).
 */
@Component
@Transactional
public class StockImportHandler implements BulkImportHandler {

    private static final int EXPORT_MAX = 50_000;

    private static final String COL_PRODUCT = "Product Code";
    private static final String COL_NAME    = "Product Name";
    private static final String COL_CURRENT = "Current On-Hand";
    private static final String COL_NEW     = "New On-Hand Qty";
    private static final String COL_COST    = "Unit Cost";
    private static final String COL_REASON  = "Reason";
    private static final String COL_NOTE    = "Note";
    private static final String COL_BRANCH  = "Branch Code";

    /** Higher-privilege capability: establishing a cost posts to the GL (ADR-0020 D-5b). */
    private static final String PERM_OPENING_SET = "INVENTORY.OPENING.SET";


    private final StockService stockService;
    private final ProductService productService;
    private final StockOnHandRepository onHands;
    private final InventoryValuationService valuation;
    private final PermissionResolver permissionResolver;
    private final AdjustTargetResolver adjustTargets;
    private final CompanyCalendar calendar;
    private final CostBasisService costBasis;
    private final JdbcTemplate jdbc;

    public StockImportHandler(StockService stockService,
                              ProductService productService,
                              StockOnHandRepository onHands,
                              InventoryValuationService valuation,
                              PermissionResolver permissionResolver,
                              AdjustTargetResolver adjustTargets,
                              CompanyCalendar calendar,
                              CostBasisService costBasis,
                              JdbcTemplate jdbc) {
        this.stockService = stockService;
        this.productService = productService;
        this.onHands = onHands;
        this.valuation = valuation;
        this.permissionResolver = permissionResolver;
        this.adjustTargets = adjustTargets;
        this.calendar      = calendar;
        this.costBasis = costBasis;
        this.jdbc = jdbc;
    }

    @Override
    public String key() {
        return "stock";
    }

    @Override
    public String displayName() {
        return "Stock on-hand levels";
    }

    @Override
    public String permissionCode() {
        return "STOCK.IMPORT";
    }

    @Override
    public List<ColumnSpec> columns(Long companyId) {
        List<String> reasons = Arrays.stream(AdjustmentReason.values()).map(Enum::name).toList();
        return List.of(
                ColumnSpec.of(COL_PRODUCT, true, "Existing product code."),
                ColumnSpec.reference(COL_NAME, "The product's name — to identify the row."),
                ColumnSpec.numberReference(COL_CURRENT,
                        "The current on-hand level at your active branch, shown for reference. Not "
                      + "imported — the difference is always computed from the live level."),
                ColumnSpec.number(COL_NEW, false,
                        "The quantity you want ON HAND. The system posts the difference from the "
                      + "current level as an adjustment. Blank = LEAVE UNCHANGED; a value equal to "
                      + "the current level is a no-op."),
                ColumnSpec.number(COL_COST, false,
                        "Buying price per unit, WITHOUT VAT when the company is registered for VAT "
                      + "(otherwise what you paid). For a product that has never been valued (stock "
                      + "brought in outside a purchase order). Sets the opening valuation ONCE, so "
                      + "the item shows a cost and value on the stock and valuation reports and "
                      + "posts cost-of-sale when sold. Blank = leave the cost as it is. Ignored "
                      + "with a note if the product is already valued — a later cost change goes "
                      + "through a purchase or a revaluation, never here."),
                ColumnSpec.choice(COL_REASON, false,
                        "Adjustment reason for the difference. Blank = COUNT_CORRECTION, which needs "
                      + "the permission to post stock counts. DAMAGE, EXPIRY, SHRINKAGE and OTHER "
                      + "cannot lower a quantity: use a write-off.", reasons),
                ColumnSpec.of(COL_NOTE, false, "Optional note recorded on the adjustment."),
                ColumnSpec.of(COL_BRANCH, false,
                        "The branch this sheet was downloaded for. A row made for another branch is "
                      + "refused. Blank = the branch chosen on the upload page."));
    }

    @Override
    public RowOutcome process(Long companyId, ImportRow row, ImportMode mode, ImportContext ctx) {
        BigDecimal target = ImportParsers.parseDecimal(row, COL_NEW);
        BigDecimal unitCost = ImportParsers.parseDecimal(row, COL_COST);
        if (unitCost != null && unitCost.signum() < 0) {
            throw new IllegalArgumentException("'" + COL_COST + "' cannot be negative.");
        }
        if (target == null && unitCost == null) {
            return RowOutcome.skip(row.rowNumber(), row.get(COL_PRODUCT),
                    "No new on-hand quantity entered — left unchanged.");
        }
        if (target != null && target.signum() < 0) {
            throw new IllegalArgumentException("'" + COL_NEW + "' cannot be negative.");
        }

        assertForThisBranch(companyId, ImportParsers.text(row, COL_BRANCH));
        String productCode = ImportParsers.requireText(row, COL_PRODUCT).trim();
        ProductDto product = resolveProduct(companyId, productCode);

        // The location this row sets — the same choice the single Adjust screen makes
        // (AdjustTargetResolver): empty rows and the in-transit location are ignored (STK-01), so a
        // product that once arrived by transfer is no longer skipped. A product genuinely held at
        // several locations is still skipped (never blocks the rest of the sheet).
        AdjustTargetResolver.Target where;
        try {
            where = adjustTargets.resolve(companyId, activeBranchId(), product.id(), null);
        } catch (IllegalArgumentException severalLocations) {
            return RowOutcome.skip(row.rowNumber(), product.code(),
                    "Stocked at several locations in this branch — set its level from Adjust "
                  + "Stock, choosing the location (a bulk set adjusts a single location only).");
        }

        BigDecimal current = where.onHand() != null && where.onHand().getQuantity() != null
                ? where.onHand().getQuantity() : BigDecimal.ZERO;
        // A blank quantity column is "leave the level alone", which is a zero delta — so a row that
        // carries only a cost still reaches the valuation step below.
        BigDecimal delta = target == null ? BigDecimal.ZERO : target.subtract(current);

        if (delta.signum() == 0 && unitCost == null) {
            return RowOutcome.skip(row.rowNumber(), product.code(),
                    "Already at " + fmt(current) + " — no change.");
        }
        if (delta.signum() != 0) {
            applyQuantity(product, delta, row, where.locationUid());
        }
        // Cost AFTER quantity, deliberately: opening value is qty × cost, so valuing first would
        // value the level the row is replacing. An adjustment can only carry an average forward, it
        // can never create one — which is why stock brought in this way (no purchase order) used to
        // sit at zero value, drop out of the valuation report, and post NO cost-of-sale when sold.
        CostOutcome cost = unitCost == null
                ? CostOutcome.NONE
                : applyOpeningCost(companyId, product, unitCost, where.locationId());

        String detail = describeOutcome(product, target, delta, cost.note());
        // Report what actually happened. A row whose cost was refused and whose level did not move
        // changed nothing, and counting it as "updated" would inflate the operator's summary.
        return delta.signum() == 0 && !cost.applied()
                ? RowOutcome.skip(row.rowNumber(), product.code(), cost.note())
                : RowOutcome.update(row.rowNumber(), detail);
    }

    /** Whether the opening valuation was actually written, plus the note to report either way. */
    private record CostOutcome(boolean applied, String note) {
        static final CostOutcome NONE = new CostOutcome(false, null);
    }

    /** Post the level change through the same service the single Adjust screen uses. */
    private void applyQuantity(ProductDto product, BigDecimal delta, ImportRow row,
                               String locationUid) {
        AdjustmentReason reason = ImportParsers.parseEnum(
                AdjustmentReason.class, row, COL_REASON, AdjustmentReason.COUNT_CORRECTION);
        String note = ImportParsers.text(row, COL_NOTE);
        // Negative-stock guard, moving-average valuation, GL posting, audit and outbox all fire
        // exactly as for a hand-entered adjustment. Branch comes from the request context.
        stockService.adjust(new AdjustStockRequest(
                product.uid(), delta, reason, note, null, null, locationUid));
    }

    private static String describeOutcome(ProductDto product, BigDecimal target,
                                           BigDecimal delta, String costNote) {
        String s = delta.signum() != 0
                ? product.code() + " → " + fmt(target) + " (" + signed(delta) + ")"
                : product.code();
        return costNote == null ? s : s + "; " + costNote;
    }

    /**
     * Set the one-time opening valuation via the ratified path (ADR-0020 D-5b), which writes
     * avg_cost + on_hand_value and posts DR Inventory / CR Opening Balance Equity.
     *
     * <p>Gated on {@code INVENTORY.OPENING.SET} in addition to the sheet's own {@code STOCK.IMPORT}:
     * this leg posts to the GL, so holding mass-import alone must not confer it. Refused rather than
     * silently dropped — a cost the operator typed and believes was applied is worse than an error.
     *
     * <p>Never overwrites an existing valuation: the service rejects an already-valued product, and
     * that refusal is reported as a note instead of failing the row, so one already-priced item does
     * not abort a sheet of hundreds.
     *
     * @return a short outcome note, or null when there was nothing to value
     */
    private CostOutcome applyOpeningCost(Long companyId, ProductDto product, BigDecimal unitCost,
                                         Long locationId) {
        if (!permissionResolver.hasPermission(
                RequestContext.get(), PERM_OPENING_SET, System.currentTimeMillis())) {
            throw new IllegalArgumentException(
                    "'" + COL_COST + "' needs the opening-valuation permission. Clear the column, or "
                  + "ask an administrator to grant it.");
        }
        // Re-read the row at the location the quantity was set on: adjust() above may have created it.
        StockOnHand soh = locationId == null ? null : onHands
                .findByCompanyIdAndBranchIdAndLocationIdAndProductId(
                        companyId, activeBranchId(), locationId, product.id())
                .orElse(null);
        if (soh == null) {
            return new CostOutcome(false, "no stock here to value");
        }
        boolean alreadyValued = soh.getAvgCost() != null
                || soh.getOnHandValue().compareTo(BigDecimal.ZERO) != 0;
        if (alreadyValued) {
            return new CostOutcome(false, "cost unchanged (already valued)");
        }
        valuation.setOpeningValue(
                new SetOpeningValuationRequest(soh.getUid(), unitCost),
                // The operator's business day in the company's zone, not the server's.
                calendar.today(companyId));
        return new CostOutcome(true, "cost " + fmt(unitCost) + " set"
                + belowCostNote(companyId, product, unitCost));
    }

    /** A cost above the selling price is usually one typed with its VAT (#598). Never refused. */
    private String belowCostNote(Long companyId, ProductDto product, BigDecimal unitCost) {
        CostBasisDto basis = costBasis.of(companyId, product.id(), null, activeBranchId());
        return basis.belowCost(unitCost, null)
                ? " - CHECK: the selling price without VAT (" + fmt(basis.sellingPriceNet())
                        + ") is below this cost"
                : "";
    }

    /** Refuses a row downloaded for another branch; sheets without the column keep working. */
    private void assertForThisBranch(Long companyId, String code) {
        if (code == null || code.isBlank()) {
            return;
        }
        String here = branchCode(companyId, activeBranchId());
        if (!code.trim().equalsIgnoreCase(here)) {
            throw new IllegalArgumentException("This row is for branch " + code.trim()
                    + ", but you are changing stock at branch " + here
                    + ". Choose the right branch on the page, or download a new sheet.");
        }
    }

    private String branchCode(Long companyId, Long branchId) {
        return jdbc.queryForObject("SELECT code FROM branches WHERE id = ? AND company_id = ?",
                String.class, branchId, companyId);
    }

    @Override
    public List<LinkedHashMap<String, String>> exportRows(Long companyId, Map<String, String> params) {
        Long branchId = activeBranchId();
        String branchCode = branchCode(companyId, branchId);

        // Current on-hand per product at the active branch, summed across locations — one query.
        Map<Long, BigDecimal> onHandByProduct = new LinkedHashMap<>();
        for (StockOnHand soh : onHands.findByCompanyIdAndBranchId(companyId, branchId, Pageable.unpaged())) {
            onHandByProduct.merge(soh.getProductId(),
                    soh.getQuantity() != null ? soh.getQuantity() : BigDecimal.ZERO, BigDecimal::add);
        }

        return productService.list(companyId, null, Pageable.unpaged()).getContent().stream()
                .filter(p -> p.stockable() && p.status() == MasterStatus.ACTIVE)
                .limit(EXPORT_MAX)
                .map(p -> exportRow(p, onHandByProduct.getOrDefault(p.id(), BigDecimal.ZERO),
                        branchCode))
                .toList();
    }

    /** One export row: current on-hand as read-only reference, New On-Hand Qty left blank to fill in. */
    private static LinkedHashMap<String, String> exportRow(ProductDto p, BigDecimal current,
                                                           String branchCode) {
        LinkedHashMap<String, String> r = new LinkedHashMap<>();
        r.put(COL_PRODUCT, p.code());
        r.put(COL_NAME, p.name());
        r.put(COL_CURRENT, fmt(current));
        r.put(COL_NEW, "");
        // Left blank like the quantity: a re-upload of an untouched export must change nothing, and
        // a blank cost means "leave the valuation as it is".
        r.put(COL_COST, "");
        r.put(COL_REASON, "");
        r.put(COL_NOTE, "");
        r.put(COL_BRANCH, branchCode);
        return r;
    }

    /**
     * Resolve an exact product code within the company via the products service (cross-module by
     * DTO, not by entity — {@link StockServiceImpl} uses the same search primitive). The search is a
     * code/name contains, so filter to an exact (case-insensitive) code match.
     */
    private ProductDto resolveProduct(Long companyId, String code) {
        return productService.list(companyId, code, Pageable.unpaged()).getContent().stream()
                .filter(p -> code.equalsIgnoreCase(p.code()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "'" + COL_PRODUCT + "' '" + code + "' was not found."));
    }

    private Long activeBranchId() {
        RequestContext.Principal p = RequestContext.get();
        if (p == null || p.branchId() == null) {
            throw new IllegalStateException("No active branch in context. Select a branch and retry.");
        }
        return p.branchId();
    }

    /** Trim trailing zeros without scientific notation, e.g. 48.000000 → "48", 2.50 → "2.5". */
    private static String fmt(BigDecimal v) {
        if (v.signum() == 0) {
            return "0";
        }
        return v.stripTrailingZeros().toPlainString();
    }

    /** Signed delta for the outcome message, e.g. "+15" / "-3". */
    private static String signed(BigDecimal delta) {
        String n = fmt(delta.abs());
        return (delta.signum() < 0 ? "-" : "+") + n;
    }
}
