package com.erp.modules.sales.service;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.sales.domain.dto.ProfitabilityReportDto;
import com.erp.modules.sales.domain.dto.ProfitabilityRowDto;
import com.erp.modules.sales.domain.dto.ProfitabilityTotalsDto;
import com.erp.modules.stock.service.RecipeUse;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.BranchReadScope;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import com.erp.modules.sales.domain.dto.ProfitabilityDepartmentRowDto;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Profitability Report (K-2026-08-30 #2) — gross sales, VAT, net, cost of sales and profit, per
 * product and in total, over a date range.
 *
 * <p><b>Where the figures come from.</b> Finalised sales invoices give gross, VAT and net directly
 * ({@code sales_invoice_lines} carries all three, so net is read rather than re-derived and cannot
 * disagree with the invoice the customer holds), then converted to the company's BASE currency line
 * by line at the rate stamped on the invoice at finalise ({@link BaseCurrencySql}) — the report is
 * headed in the base currency, and profit is base net less base cost. Cost of sales is the value of the
 * {@code SALE_ISSUE} stock movement posted for the same invoice — the cost at the moment of sale,
 * not today's average, which is what makes the profit reproducible months later.
 *
 * <p><b>POS item returns (ADR-0072) are netted</b>, revenue and cost together, in the window the
 * return was made: the returned lines come off quantity, gross, VAT, net, discount and the tax
 * split (at the original invoice's rate), and the cost put back by the return's
 * {@code SALE_REVERSAL} movement (source document type {@code POS_SALE_RETURN}, source = the return
 * uid, at the ORIGINAL issue cost) comes off cost of sales. Cost is read from those movements, not
 * pro-rated from the sold line, because that is exactly what the stock ledger and the GL carry
 * (kits explode into components, and the unit cost is the invoice's own issue cost) and it is the
 * same SALE_ISSUE-style source this report already uses for the sale. The movement is posted when
 * the outbox event is dispatched, a moment after the return.
 *
 * <p><b>Why two queries rather than one join.</b> Exactly the reason {@link SalesReportQuery}
 * documents: {@code StockPostingService}'s idempotency key is (source_event_uid, product_id), so at
 * most one SALE_ISSUE row exists per (invoice, product), while an invoice may carry TWO lines for
 * one product (a price-override split). Joining the movement onto both lines in one grouped query
 * would fan its value across them and silently double-count cost of sales — on a profit report, the
 * one number nobody would catch by eye.
 *
 * <p><b>Unknown cost is reported as unknown.</b> A SALE_ISSUE with a null {@code value_amount} means
 * that stock was sold before any cost was ever established for it. Treating that as zero does not
 * make the profit conservative — it reports the entire sale as profit. Such a product's cost AND
 * profit are both null here, and the totals count them, exactly as the ratified honest-margin rule
 * on the Sales Report requires. A profit report that quietly overstates profit is worse than none.
 *
 * <p><b>Recipe dishes and kits carry their ingredients' cost (G-08).</b> A line sold with a recipe
 * is exploded at sale, so its SALE_ISSUE movements are on the ingredients. Those invoices (and every
 * POS return) go through {@link RecipeCostAttributor}, which gives the ingredients' cost to the line
 * that consumed them — exactly, or as unknown; never a dish at cost 0 and 100% margin.
 *
 * <p>Cross-module reads (products, branches, companies) are scalar native-SQL joins — no entity or
 * service crosses the module boundary.
 */
@Component
@Transactional(readOnly = true)
public class ProfitabilityReportQuery {

    /** Percentage scale on the department view, matching the client's own report (two decimals). */
    private static final int PCT_SCALE = 2;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private static final String DEFAULT_TIME_ZONE = "Africa/Dar_es_Salaam";

    private final JdbcTemplate jdbc;
    private final ScopeGuard   scopeGuard;
    private final BranchReadGuard branchGuard;

    public ProfitabilityReportQuery(JdbcTemplate jdbc, ScopeGuard scopeGuard,
            BranchReadGuard branchGuard) {
        this.jdbc       = jdbc;
        this.scopeGuard = scopeGuard;
        this.branchGuard = branchGuard;
    }

    /**
     * @param branchUid optional; null covers every branch in the company
     */
    public ProfitabilityReportDto report(Long companyId, LocalDate fromDate, LocalDate toDate,
                                          String branchUid) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);

        if (fromDate == null || toDate == null) {
            throw new IllegalArgumentException("Choose the dates this report should cover.");
        }
        if (toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("The end date cannot be before the start date.");
        }

        CompanyHeader header = loadCompanyHeader(companyId);
        ZoneId zone = ZoneId.of(header.timeZone() != null ? header.timeZone() : DEFAULT_TIME_ZONE);

        // finalised_at is timestamptz; bind OffsetDateTime, not a raw Instant — the PG JDBC driver
        // cannot infer the SQL type for java.time.Instant via JdbcTemplate.
        OffsetDateTime from = fromDate.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime to   = toDate.plusDays(1).atStartOfDay(zone).toOffsetDateTime();

        NamedRef branch = resolveNamedRef("branches", "name", branchUid, companyId, "Branch");

        BranchReadScope scope = branchGuard.readScope(principal, companyId, branch != null ? branch.id() : null);

        String filterSql = scope.sql("i.branch_id");
        List<Object> filterParams = new ArrayList<>();
        if (branch != null) {
            filterSql = " AND i.branch_id = ?";
            filterParams.add(branch.id());
        }

        Views views = queryRows(companyId, from, to, filterSql, filterParams);
        List<ProfitabilityRowDto> rows = views.products();

        ReportCompanyHeaderDto companyDto = new ReportCompanyHeaderDto(
                header.name(), header.legalName(),
                header.addressLine1(), header.addressLine2(),
                header.city(), header.region(), header.country(),
                header.contactPhone(), header.contactEmail(),
                header.taxId(), header.vrn());

        return new ProfitabilityReportDto(
                companyDto,
                fromDate.toString(),
                toDate.toString(),
                branch != null ? branch.name() : null,
                header.baseCurrency(),
                rows,
                views.departments(),
                totalsOf(rows),
                Instant.now().toString());
    }

    // -------------------------------------------------------------------------

    /** Both views of the same figures, built from one pass over the data. */
    record Views(List<ProfitabilityRowDto> products,
                 List<ProfitabilityDepartmentRowDto> departments,
                 List<ProductCost> costs) {}

    /**
     * One product's net sales and cost, for the food-cost report (ADR-0085 B-5).
     *
     * @param cost null when it is not known: some of it left stock before it had a cost, or nothing
     *             left stock for it at all (a dish without a recipe), which is not a cost of zero
     */
    public record ProductCost(Long productId, String name, String department, BigDecimal quantity,
                              BigDecimal net, BigDecimal cost) {}

    /**
     * The figures of this report for till sales only, net of returns. Public so that the call reaches
     * the bean behind its transactional proxy; the caller has checked access and gives the branch
     * filter on {@code i.branch_id}.
     */
    public List<ProductCost> tillProductCosts(Long companyId, OffsetDateTime from, OffsetDateTime to,
                                              String branchFilter, List<Object> filterParams) {
        return queryRows(companyId, from, to, branchFilter + " AND i.origin = 'POS'", filterParams)
                .costs();
    }

    private Views queryRows(Long companyId, OffsetDateTime from,
                            OffsetDateTime to, String filterSql,
                            List<Object> filterParams) {
        // Money is converted to BASE line by line at the rate stamped on each invoice
        // (BaseCurrencySql). Cost of sales is already base, so profit = base net − base cost; summing
        // a USD line at face would subtract a TZS cost from USD revenue.
        int baseScale = BaseCurrencySql.baseScale(jdbc, companyId);
        String rate = "i.fx_rate";

        // Parameter order follows the SQL text: the sold lines, then the POS item returns.
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(from);
        params.add(to);
        params.addAll(filterParams);
        params.add(companyId);
        params.add(from);
        params.add(to);
        params.addAll(filterParams);

        // ADR-0072: net of POS item returns, dated by the return (see PosReturnSql). The sold lines
        // and the returned lines (as negatives) are one UNION ALL, so a product that was only
        // returned in the window still gets its row, and every figure is a single SUM.
        String sql = """
                SELECT t.product_id                AS product_id,
                       COALESCE(p.code, MAX(t.product_code)) AS product_code,
                       COALESCE(p.name, MAX(t.product_name)) AS product_name,
                       COALESCE(NULLIF(TRIM(p.category), ''), '(no department)') AS department,
                       COALESCE(NULLIF(TRIM(u.symbol), ''), u.code) AS base_unit,
                       SUM(t.qty)                  AS qty_sold,
                       SUM(t.gross)                AS gross_sales,
                       SUM(t.vat)                  AS vat_amount,
                       SUM(t.net)                  AS net_amount,
                       SUM(t.discount)             AS discount,
                       SUM(CASE WHEN t.vat_status = 'STANDARD'   THEN t.net ELSE 0 END) AS vat_portion,
                       SUM(CASE WHEN t.vat_status = 'EXEMPT'     THEN t.net ELSE 0 END) AS exempt_portion,
                       SUM(CASE WHEN t.vat_status = 'ZERO_RATED' THEN t.net ELSE 0 END) AS zero_rated_portion
                FROM (
                    SELECT l.product_id AS product_id, l.product_code AS product_code,
                           l.product_name AS product_name, l.vat_status AS vat_status,
                           l.qty_in_base AS qty, """
                + BaseCurrencySql.grossToBase("l.net_amount", "l.vat_amount", rate, baseScale)
                + " AS gross, "
                + BaseCurrencySql.toBase("l.vat_amount", rate, baseScale) + " AS vat, "
                + BaseCurrencySql.toBase("l.net_amount", rate, baseScale) + " AS net, "
                // RPT-16: every discount (line amount, line %, document share), VAT-inclusive.
                + BaseCurrencySql.lineDiscountToBase(rate, baseScale) + " AS discount "
                + """
                    FROM sales_invoice_lines l
                    JOIN sales_invoices i ON i.id = l.invoice_id
                    WHERE i.company_id = ?
                      AND i.status = 'FINALISED'
                      AND i.finalised_at >= ?
                      AND i.finalised_at <  ?
                """ + filterSql + """

                    UNION ALL
                    SELECT l.product_id, l.product_code, l.product_name, l.vat_status,
                           -rl.qty_returned_base, """
                + "-" + PosReturnSql.gross(baseScale) + ", "
                + "-" + PosReturnSql.vat(baseScale) + ", "
                + "-" + PosReturnSql.net(baseScale) + ", "
                + "-" + PosReturnSql.discount(baseScale) + " "
                + PosReturnSql.RETURNED_FROM
                + """
                    WHERE rt.company_id = ?
                      AND rt.created_at >= ?
                      AND rt.created_at <  ?
                """ + filterSql + """

                ) t
                LEFT JOIN products p ON p.id = t.product_id AND p.company_id = ?
                LEFT JOIN units_of_measure u ON u.id = p.base_unit_id
                GROUP BY t.product_id, p.code, p.name, p.category, u.symbol, u.code
                ORDER BY 2 NULLS LAST
                """;
        params.add(companyId);

        List<Object[]> raw = new ArrayList<>(jdbc.query(sql,
                (rs, rowNum) -> new Object[]{
                        rs.getLong("product_id"),
                        rs.getString("product_code"),
                        rs.getString("product_name"),
                        rs.getBigDecimal("qty_sold"),
                        rs.getBigDecimal("gross_sales"),
                        rs.getBigDecimal("vat_amount"),
                        rs.getBigDecimal("net_amount"),
                        rs.getString("department"),
                        rs.getBigDecimal("discount"),
                        rs.getBigDecimal("vat_portion"),
                        rs.getBigDecimal("exempt_portion"),
                        rs.getBigDecimal("zero_rated_portion"),
                        rs.getString("base_unit")
                },
                params.toArray()));

        Map<Long, Cogs> cogsByProduct = queryCogsByProduct(companyId, from, to, filterSql, filterParams);

        // G-08: cost attributed to a product that sold nothing in the window (an ingredient whose
        // invoice had no recipe line left to carry it) still gets a row, so it is never silently
        // dropped from the totals.
        java.util.Set<Long> shown = new java.util.HashSet<>();
        for (Object[] r : raw) {
            shown.add((Long) r[0]);
        }
        List<Long> leftover = cogsByProduct.entrySet().stream()
                .filter(e -> !shown.contains(e.getKey()))
                .filter(e -> e.getValue().unvaluedMovements() > 0
                        || zeroIfNull(e.getValue().value()).signum() != 0)
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
        raw.addAll(costOnlyRows(companyId, leftover));

        List<ProfitabilityRowDto> rows = new ArrayList<>(raw.size());
        List<ProductCost> costs = new ArrayList<>(raw.size());
        Map<String, DeptAcc> dept = new java.util.LinkedHashMap<>();
        for (Object[] r : raw) {
            Long       productId = (Long) r[0];
            BigDecimal netAmount = zeroIfNull((BigDecimal) r[6]);

            Cogs cogsRow = cogsByProduct.get(productId);
            // Some of this product's stock left the shelf before it had ever been costed. The cost
            // we can see is an understatement of unknown size, so neither it nor a profit derived
            // from it is reportable — see the class javadoc.
            boolean costUnknown = cogsRow != null && cogsRow.unvaluedMovements() > 0;

            BigDecimal costOfSales = costUnknown
                    ? null
                    : (cogsRow != null ? zeroIfNull(cogsRow.value()) : BigDecimal.ZERO);
            BigDecimal profit = costOfSales != null ? netAmount.subtract(costOfSales) : null;

            rows.add(new ProfitabilityRowDto(
                    (String) r[1],
                    (String) r[2],
                    zeroIfNull((BigDecimal) r[3]),
                    zeroIfNull((BigDecimal) r[4]),
                    zeroIfNull((BigDecimal) r[5]),
                    netAmount,
                    costOfSales,
                    profit,
                    (String) r[12]));

            costs.add(new ProductCost(productId, (String) r[2], (String) r[7],
                    zeroIfNull((BigDecimal) r[3]), netAmount, cogsRow == null ? null : costOfSales));

            dept.computeIfAbsent((String) r[7], DeptAcc::new).add(r, costOfSales);
        }
        return new Views(rows, dept.values().stream().map(DeptAcc::toRow).toList(), costs);
    }

    /**
     * Accumulates one department. Kept as a mutable accumulator rather than a stream collector
     * because an unknown cost has to poison the department's cost and every figure drawn from it,
     * and that is a rule, not a sum.
     *
     * <p>Package-private so the identities the client reconciles on can be pinned against their own
     * figures without a database standing in the way.
     */
    static final class DeptAcc {
        private final String name;
        private BigDecimal gross = BigDecimal.ZERO;
        private BigDecimal discount = BigDecimal.ZERO;
        private BigDecimal vat = BigDecimal.ZERO;
        private BigDecimal net = BigDecimal.ZERO;
        private BigDecimal vatPortion = BigDecimal.ZERO;
        private BigDecimal exemptPortion = BigDecimal.ZERO;
        private BigDecimal zeroPortion = BigDecimal.ZERO;
        private BigDecimal cost = BigDecimal.ZERO;
        private int unknownCost = 0;

        DeptAcc(String name) {
            this.name = name;
        }

        void add(Object[] r, BigDecimal costOfSales) {
            gross         = gross.add(zeroIfNull((BigDecimal) r[4]));
            vat           = vat.add(zeroIfNull((BigDecimal) r[5]));
            net           = net.add(zeroIfNull((BigDecimal) r[6]));
            discount      = discount.add(zeroIfNull((BigDecimal) r[8]));
            vatPortion    = vatPortion.add(zeroIfNull((BigDecimal) r[9]));
            exemptPortion = exemptPortion.add(zeroIfNull((BigDecimal) r[10]));
            zeroPortion   = zeroPortion.add(zeroIfNull((BigDecimal) r[11]));
            if (costOfSales == null) {
                unknownCost++;
            } else {
                cost = cost.add(costOfSales);
            }
        }

        ProfitabilityDepartmentRowDto toRow() {
            // One uncosted product makes the whole department's cost an understatement of unknown
            // size. Reporting a contribution drawn from it would overstate profit, which is the
            // exact failure the honest-margin fix existed to end.
            BigDecimal costOut = unknownCost > 0 ? null : cost;
            BigDecimal contribution = costOut != null ? net.subtract(costOut) : null;
            BigDecimal margin = contribution != null && net.signum() != 0
                    ? contribution.multiply(HUNDRED).divide(net, PCT_SCALE, RoundingMode.HALF_UP)
                    : null;
            // Markup on a zero cost is unanswerable, not infinite.
            BigDecimal markup = contribution != null && costOut != null && costOut.signum() != 0
                    ? contribution.multiply(HUNDRED).divide(costOut, PCT_SCALE, RoundingMode.HALF_UP)
                    : null;
            // RPT-16: gross accumulates what was CHARGED (net + VAT). The client's layout reads
            // Gross Sales - Discount = Net Sales, so Gross Sales is the pre-discount value and Net
            // Sales the charged figure, which also keeps Net Sales = Net Amount + VAT.
            return new ProfitabilityDepartmentRowDto(
                    name, gross.add(discount), discount, gross, net, vat,
                    vatPortion, exemptPortion, zeroPortion,
                    costOut, contribution, margin, markup, unknownCost);
        }
    }

    /**
     * Cost of sale for one product, plus how much of it could not be costed at all.
     *
     * @param unvaluedMovements SALE_ISSUE rows carrying no {@code value_amount} — stock sold before
     *                          any cost was established for it
     */
    private record Cogs(BigDecimal value, long unvaluedMovements) {}

    /**
     * Does this line product explode into components at issue (ADR-0058, mirrors
     * {@code RecipeExplosionResolver.shouldExplodeAtIssue})? A point-of-sale recipe, or a
     * non-stockable phantom with an ACTIVE manufacturing BOM.
     */
    private static String explodes(String productIdCol) {
        return "(EXISTS (SELECT 1 FROM product_components xpc WHERE xpc.composed_product_id = "
                + productIdCol + ") OR EXISTS (SELECT 1 FROM products xp JOIN boms xb"
                + " ON xb.parent_product_id = xp.id AND xb.status = 'ACTIVE'"
                + " WHERE xp.id = " + productIdCol + " AND xp.stockable = false))";
    }

    /**
     * Was this line exploded on its own document? An item made in batches leaves stock as itself
     * (ADR-0085 B-3), but its sales from before it was marked so were exploded: the document's own
     * movements tell which. {@code docUid} is the document the movements point at.
     */
    private static String explodedOn(String productIdCol, String docUid) {
        return "(" + explodes(productIdCol) + " AND NOT EXISTS (SELECT 1 FROM products bp"
                + " JOIN stock_movements bm ON bm.product_id = bp.id AND bm.source_document_uid = "
                + docUid + " AND bm.company_id = bp.company_id"
                + " WHERE bp.id = " + productIdCol + " AND bp.made_in_batches))";
    }

    /**
     * An invoice whose movements cannot simply be grouped by their own product (G-08): it sold a
     * recipe line, or something moved on it that is not one of its line products. Alias {@code i}.
     */
    private static final String RECIPE_INVOICE = "(EXISTS (SELECT 1 FROM sales_invoice_lines cl"
            + " WHERE cl.invoice_id = i.id AND " + explodes("cl.product_id") + ")"
            + " OR EXISTS (SELECT 1 FROM stock_movements cm WHERE cm.source_document_uid = i.uid"
            + " AND cm.company_id = i.company_id AND cm.movement_type = 'SALE_ISSUE'"
            + " AND NOT EXISTS (SELECT 1 FROM sales_invoice_lines cl2 WHERE cl2.invoice_id = i.id"
            + " AND cl2.product_id = cm.product_id)))";

    /**
     * An invoice raised from a sales order's delivery. Its stock left on the DELIVERY
     * (DeliveryIssueStockHandler posts the SALE_ISSUE with source = the delivery uid; the invoice
     * itself moves nothing), so its cost is read from the delivery's movements. Alias {@code i}.
     */
    private static final String DELIVERY_INVOICE =
            "(i.origin = 'SALES_ORDER' AND i.source_delivery_uid IS NOT NULL)";

    /** Invoices whose movements are attributed to lines by {@link RecipeCostAttributor}. */
    private static final String ATTRIBUTED_INVOICE = "(" + RECIPE_INVOICE + " OR " + DELIVERY_INVOICE + ")";

    /** The document whose SALE_ISSUE movements carry this invoice's cost. Aliases {@code i}. */
    private static final String ISSUE_DOC_UID =
            "CASE WHEN " + DELIVERY_INVOICE + " THEN i.source_delivery_uid ELSE i.uid END";

    /**
     * Share of a delivery's cost this invoice bills, per product on the invoice (1 for an ingredient
     * moved but not billed as itself, and for every non-delivery invoice). Guards a delivery
     * invoiced in more than one invoice from being costed twice. Aliases {@code i}, {@code sm},
     * {@code il}, {@code dq}.
     */
    private static final String DELIVERY_SHARE = "CASE WHEN " + DELIVERY_INVOICE
            + " AND il.q IS NOT NULL AND dq.q > 0 THEN LEAST(1, il.q / dq.q) ELSE 1 END";

    private Map<Long, Cogs> queryCogsByProduct(Long companyId, OffsetDateTime from, OffsetDateTime to,
                                                String filterSql, List<Object> filterParams) {
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(from);
        params.add(to);
        params.addAll(filterParams);

        // Invoices that sold only products issued as themselves: the movement's product IS the sold
        // product, so cost groups straight onto it in SQL (the bulk of the volume).
        String sql = """
                SELECT sm.product_id AS product_id,
                       COALESCE(SUM(ABS(sm.value_amount)), 0) AS cogs,
                       COUNT(*) FILTER (WHERE sm.value_amount IS NULL) AS unvalued
                FROM stock_movements sm
                JOIN sales_invoices i ON i.uid = sm.source_document_uid
                WHERE sm.company_id = ?
                  AND sm.movement_type = 'SALE_ISSUE'
                  AND i.status = 'FINALISED'
                  AND i.finalised_at >= ?
                  AND i.finalised_at <  ?
                """ + filterSql + " AND NOT " + ATTRIBUTED_INVOICE + """

                GROUP BY sm.product_id
                """;

        Map<Long, Cogs> result = new HashMap<>();
        // Block body, not an expression: Map.put RETURNS a value, which makes the lambda match
        // ResultSetExtractor as well as RowCallbackHandler and the overload ambiguous.
        jdbc.query(sql,
                rs -> {
                    result.put(rs.getLong("product_id"),
                            new Cogs(rs.getBigDecimal("cogs"), rs.getLong("unvalued")));
                },
                params.toArray());

        // G-08: invoices that sold a recipe dish or kit. Their SALE_ISSUE movements are on the
        // ingredients, so the cost is attributed back to the sold line (RecipeCostAttributor) —
        // exactly, or as unknown, never as a zero cost on the dish.
        List<RecipeCostAttributor.DocLine> lines = jdbc.query(
                "SELECT i.id AS doc_id, l.product_id AS product_id, SUM(l.qty_in_base) AS qty, "
                        + "bool_or(" + explodedOn("l.product_id", ISSUE_DOC_UID) + ") AS composed "
                        + "FROM sales_invoice_lines l JOIN sales_invoices i ON i.id = l.invoice_id "
                        + "WHERE i.company_id = ? AND i.status = 'FINALISED' "
                        + "AND i.finalised_at >= ? AND i.finalised_at < ? " + filterSql
                        + " AND " + ATTRIBUTED_INVOICE + " GROUP BY i.id, l.product_id",
                (rs, n) -> new RecipeCostAttributor.DocLine(rs.getLong("doc_id"),
                        rs.getLong("product_id"), rs.getBigDecimal("qty"), rs.getBoolean("composed")),
                params.toArray());
        List<RecipeCostAttributor.DocMove> moves = jdbc.query(
                "SELECT i.id AS doc_id, sm.product_id AS product_id, "
                        + "SUM(ABS(sm.quantity) * " + DELIVERY_SHARE + ") AS qty, "
                        + RecipeUse.SQL_DISH_ID + " AS dish_id, "
                        + "COALESCE(SUM(ABS(sm.value_amount) * " + DELIVERY_SHARE + "), 0) AS cogs, "
                        + "COUNT(*) FILTER (WHERE sm.value_amount IS NULL) AS unvalued "
                        + "FROM stock_movements sm JOIN sales_invoices i ON sm.source_document_uid = "
                        + ISSUE_DOC_UID + " "
                        + "LEFT JOIN (SELECT invoice_id, product_id, SUM(qty_in_base) AS q "
                        + "FROM sales_invoice_lines GROUP BY invoice_id, product_id) il "
                        + "ON il.invoice_id = i.id AND il.product_id = sm.product_id "
                        + "LEFT JOIN (SELECT d.uid AS duid, dl.product_id, SUM(dl.qty_delivered_base) AS q "
                        + "FROM deliveries d JOIN delivery_lines dl ON dl.delivery_id = d.id "
                        + "GROUP BY d.uid, dl.product_id) dq "
                        + "ON dq.duid = i.source_delivery_uid AND dq.product_id = sm.product_id "
                        + "WHERE sm.company_id = ? AND sm.movement_type = 'SALE_ISSUE' "
                        + "AND i.status = 'FINALISED' AND i.finalised_at >= ? AND i.finalised_at < ? "
                        + filterSql + " AND " + ATTRIBUTED_INVOICE + " GROUP BY i.id, sm.product_id, dish_id",
                docMoveMapper(),
                params.toArray());
        mergeInto(result, attributed(lines, moves), BigDecimal.ONE);

        // ADR-0072: cost put back by POS item returns - the SALE_REVERSAL movements
        // PosSaleReturnStockHandler posts at the ORIGINAL issue cost, source document = the return -
        // comes off the product's cost in the window of the return, matching its revenue above.
        // (Taken from the movements rather than pro-rated from the sold line's issue so a kit's
        // exploded components and a changed average cost are exact, and the figure equals what the
        // GL's Dr Inventory / Cr COGS carried.) A reversal with no value means the issue had no
        // cost either, so the product's cost is unknown, like a sale. The return explodes a recipe
        // line into its ingredients exactly as the sale did, so the put-back cost is attributed to
        // the returned line by the same rule (G-08) — a dish's return reverses the dish's cost.
        List<RecipeCostAttributor.DocLine> returnedLines = jdbc.query(
                "SELECT rt.id AS doc_id, l.product_id AS product_id, "
                        + "SUM(rl.qty_returned_base) AS qty, "
                        + "bool_or(" + explodedOn("l.product_id", "rt.uid") + ") AS composed "
                        + PosReturnSql.RETURNED_FROM
                        + " WHERE rt.company_id = ? AND rt.created_at >= ? AND rt.created_at < ? "
                        + filterSql + " GROUP BY rt.id, l.product_id",
                (rs, n) -> new RecipeCostAttributor.DocLine(rs.getLong("doc_id"),
                        rs.getLong("product_id"), rs.getBigDecimal("qty"), rs.getBoolean("composed")),
                params.toArray());
        List<RecipeCostAttributor.DocMove> reversals = jdbc.query(
                "SELECT rt.id AS doc_id, sm.product_id AS product_id, SUM(ABS(sm.quantity)) AS qty, "
                        + RecipeUse.SQL_DISH_ID + " AS dish_id, "
                        + "COALESCE(SUM(ABS(sm.value_amount)), 0) AS cogs, "
                        + "COUNT(*) FILTER (WHERE sm.value_amount IS NULL) AS unvalued "
                        + PosReturnSql.COST_REVERSAL_FROM
                        + " WHERE sm.company_id = ? AND " + PosReturnSql.COST_REVERSAL_WHERE
                        + " AND rt.created_at >= ? AND rt.created_at < ? "
                        + filterSql + " GROUP BY rt.id, sm.product_id, dish_id",
                docMoveMapper(),
                params.toArray());
        mergeInto(result, attributed(returnedLines, reversals), BigDecimal.ONE.negate());

        // ADR-0093: goods not kept in stock and without a recipe moved nothing, so there is no cost
        // to find. Unknown, never zero.
        NoCostSql.linesByProduct(jdbc, companyId, from, to, filterSql, filterParams)
                .forEach((productId, count) -> result.merge(productId, new Cogs(BigDecimal.ZERO, count),
                        (x, y) -> new Cogs(x.value(), x.unvaluedMovements() + y.unvaluedMovements())));
        return result;
    }

    private static org.springframework.jdbc.core.RowMapper<RecipeCostAttributor.DocMove>
            docMoveMapper() {
        return (rs, n) -> new RecipeCostAttributor.DocMove(rs.getLong("doc_id"),
                rs.getLong("product_id"), rs.getBigDecimal("qty"), rs.getBigDecimal("cogs"),
                rs.getLong("unvalued"), rs.getObject("dish_id", Long.class));
    }

    /** Runs the attribution, loading the recipes of the recipe lines involved. */
    private Map<Long, RecipeCostAttributor.Cost> attributed(List<RecipeCostAttributor.DocLine> lines,
                                                           List<RecipeCostAttributor.DocMove> moves) {
        if (lines.isEmpty() && moves.isEmpty()) {
            return Map.of();
        }
        List<Long> dishes = lines.stream().filter(RecipeCostAttributor.DocLine::composed)
                .map(RecipeCostAttributor.DocLine::productId).distinct().toList();
        return RecipeCostAttributor.attribute(lines, moves, loadRecipes(dishes));
    }

    /**
     * The recipe each dish explodes into, per one unit sold: its ACTIVE BOM when it has one (the
     * resolver prefers it), scaled by output, yield and scrap exactly as single-level explosion does;
     * otherwise its point-of-sale {@code product_components}.
     */
    private Map<Long, Map<Long, BigDecimal>> loadRecipes(List<Long> dishes) {
        Map<Long, Map<Long, BigDecimal>> recipes = new HashMap<>();
        if (dishes.isEmpty()) {
            return recipes;
        }
        String in = String.join(",", java.util.Collections.nCopies(dishes.size(), "?"));
        List<Object> params = new ArrayList<>(dishes);
        params.addAll(dishes);
        jdbc.query("SELECT pc.composed_product_id AS dish, pc.component_product_id AS comp, "
                        + "pc.quantity * 100 / pc.yield_percent AS per_unit FROM product_components pc "
                        + "WHERE pc.composed_product_id IN (" + in + ") AND NOT EXISTS ("
                        + "SELECT 1 FROM boms b WHERE b.parent_product_id = pc.composed_product_id "
                        + "AND b.status = 'ACTIVE') "
                        + "UNION ALL SELECT b.parent_product_id, bc.component_product_id, "
                        + "bc.qty_per / b.output_qty * 100 / b.yield_percent * 100 "
                        + "/ (100 - bc.scrap_percent) "
                        + "FROM boms b JOIN bom_components bc ON bc.bom_id = b.id "
                        + "WHERE b.status = 'ACTIVE' AND b.parent_product_id IN (" + in + ")",
                rs -> {
                    recipes.computeIfAbsent(rs.getLong("dish"), k -> new HashMap<>())
                            .put(rs.getLong("comp"), rs.getBigDecimal("per_unit"));
                },
                params.toArray());
        return recipes;
    }

    private static void mergeInto(Map<Long, Cogs> result,
                                  Map<Long, RecipeCostAttributor.Cost> add, BigDecimal sign) {
        add.forEach((productId, c) -> {
            Cogs prior = result.get(productId);
            BigDecimal priorValue = prior == null ? BigDecimal.ZERO : zeroIfNull(prior.value());
            long priorUnvalued = prior == null ? 0L : prior.unvaluedMovements();
            result.put(productId, new Cogs(priorValue.add(c.value().multiply(sign)),
                    priorUnvalued + c.unvalued()));
        });
    }

    /** Rows for products that carry cost but sold nothing in the window (see the caller). */
    private List<Object[]> costOnlyRows(Long companyId, List<Long> productIds) {
        if (productIds.isEmpty()) {
            return List.of();
        }
        String in = String.join(",", java.util.Collections.nCopies(productIds.size(), "?"));
        List<Object> params = new ArrayList<>(productIds);
        params.add(companyId);
        return jdbc.query("SELECT p.id, p.code, p.name, "
                        + "COALESCE(NULLIF(TRIM(p.category), ''), '(no department)') AS department, "
                        + "COALESCE(NULLIF(TRIM(u.symbol), ''), u.code) AS base_unit "
                        + "FROM products p LEFT JOIN units_of_measure u ON u.id = p.base_unit_id "
                        + "WHERE p.id IN (" + in + ") AND p.company_id = ? ORDER BY p.code",
                (rs, n) -> new Object[]{
                        rs.getLong("id"), rs.getString("code"), rs.getString("name"),
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        rs.getString("department"),
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        rs.getString("base_unit")},
                params.toArray());
    }

    /**
     * Sums what is known and counts what is not.
     *
     * <p>Package-private and static so the arithmetic — specifically, that an unknown cost is
     * EXCLUDED from the totals rather than added in as zero — can be exercised without a database.
     */
    static ProfitabilityTotalsDto totalsOf(List<ProfitabilityRowDto> rows) {
        BigDecimal qty    = BigDecimal.ZERO;
        BigDecimal gross  = BigDecimal.ZERO;
        BigDecimal vat    = BigDecimal.ZERO;
        BigDecimal net    = BigDecimal.ZERO;
        BigDecimal cost   = BigDecimal.ZERO;
        BigDecimal profit = BigDecimal.ZERO;
        int unknownCost   = 0;

        for (ProfitabilityRowDto r : rows) {
            qty   = qty.add(zeroIfNull(r.qtySold()));
            gross = gross.add(zeroIfNull(r.grossSales()));
            vat   = vat.add(zeroIfNull(r.vatAmount()));
            net   = net.add(zeroIfNull(r.netAmount()));
            if (r.costOfSales() != null && r.profit() != null) {
                cost   = cost.add(r.costOfSales());
                profit = profit.add(r.profit());
            } else {
                unknownCost++;
            }
        }
        // No row has a known cost: the totals are unknown too, not 0.00.
        boolean nothingKnown = unknownCost > 0 && unknownCost == rows.size();
        return new ProfitabilityTotalsDto(qty, gross, vat, net, nothingKnown ? null : cost,
                nothingKnown ? null : profit, unknownCost);
    }

    private static BigDecimal zeroIfNull(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    private NamedRef resolveNamedRef(String table, String nameColumn, String uid,
                                      Long companyId, String entityName) {
        if (uid == null || uid.isBlank()) {
            return null;
        }
        String sql = "SELECT id, " + nameColumn + " AS name FROM " + table
                + " WHERE uid = ? AND company_id = ?";
        List<NamedRef> found = jdbc.query(sql,
                (rs, rowNum) -> new NamedRef(rs.getLong("id"), rs.getString("name")),
                uid, companyId);
        if (found.isEmpty()) {
            throw NotFoundException.of(entityName, uid);
        }
        return found.get(0);
    }

    private CompanyHeader loadCompanyHeader(Long companyId) {
        List<CompanyHeader> found = jdbc.query(
                """
                SELECT name, legal_name, tax_id, vrn, contact_phone, contact_email,
                       address_line1, address_line2, city, region, country, time_zone, base_currency
                FROM companies
                WHERE id = ?
                """,
                (rs, rowNum) -> new CompanyHeader(
                        rs.getString("name"),
                        rs.getString("legal_name"),
                        rs.getString("tax_id"),
                        rs.getString("vrn"),
                        rs.getString("contact_phone"),
                        rs.getString("contact_email"),
                        rs.getString("address_line1"),
                        rs.getString("address_line2"),
                        rs.getString("city"),
                        rs.getString("region"),
                        rs.getString("country"),
                        rs.getString("time_zone"),
                        rs.getString("base_currency")),
                companyId);
        if (found.isEmpty()) {
            throw new NotFoundException("Company not found.");
        }
        return found.get(0);
    }

    // -------------------------------------------------------------------------

    private record NamedRef(Long id, String name) {}

    private record CompanyHeader(String name, String legalName, String taxId, String vrn,
                                  String contactPhone, String contactEmail,
                                  String addressLine1, String addressLine2,
                                  String city, String region, String country,
                                  String timeZone, String baseCurrency) {}
}
