package com.erp.modules.sales.service;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.sales.domain.dto.SalesReportDto;
import com.erp.modules.sales.domain.dto.SalesReportRowDto;
import com.erp.modules.sales.domain.dto.SalesReportTotalsDto;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.BranchReadScope;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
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
 * Per-product Sales Register over a date range (SAM Electronix go-live).
 *
 * <p>Every money figure is in the company's BASE currency: line amounts are converted at the rate
 * stamped on their invoice at finalise ({@link BaseCurrencySql}), so a foreign-currency sale is
 * neither added at 1:1 nor margined against a base-currency cost.
 *
 * <p>{@code amount} is GROSS (VAT-inclusive) sales; {@code margin} = net sales less cost-of-sale
 * at time of sale, matched to the {@code SALE_ISSUE} stock movement posted for the same invoice
 * (ADR-0020 D-2). Enriches with product/agent/route/supplier/branch/company via native SQL joins —
 * scalar cross-module reads (same pattern as {@code StockValuationQuery}; ADR boundary rule: no
 * entity/service import across modules).
 *
 * <p><b>POS item returns (ADR-0072)</b> are netted: the returned lines come off quantity, discount,
 * VAT, net and gross in the window the return was made (the date the GL, the VAT return and the till
 * dashboard use), converted at the original invoice's rate; the cost put back by the return's
 * SALE_REVERSAL stock movement (original issue cost) comes off cost of sale. Back-office credit
 * notes and whole-sale voids are unchanged (a void drops the invoice itself).
 *
 * <p>Cost-of-sale is computed with a SEPARATE query rather than joining {@code stock_movements}
 * directly onto {@code sales_invoice_lines} in the main aggregate: {@code StockPostingService}'s
 * idempotency key is {@code (source_event_uid, product_id)}, so at most one {@code SALE_ISSUE} row
 * exists per (invoice, product) — but an invoice CAN carry two lines for the same product (e.g. a
 * price-override split). Joining the single movement row onto both lines in one grouped query would
 * fan the movement's value out across every matching line, double-counting COGS silently. Two
 * queries merged in Java avoids that entirely.
 */
@Component
@Transactional(readOnly = true)
public class SalesReportQuery {

    private static final String DEFAULT_TIME_ZONE = "Africa/Dar_es_Salaam";

    private final JdbcTemplate jdbc;
    private final ScopeGuard   scopeGuard;
    private final BranchReadGuard branchGuard;

    public SalesReportQuery(JdbcTemplate jdbc, ScopeGuard scopeGuard,
            BranchReadGuard branchGuard) {
        this.jdbc       = jdbc;
        this.scopeGuard = scopeGuard;
        this.branchGuard = branchGuard;
    }

    public SalesReportDto report(Long companyId, LocalDate fromDate, LocalDate toDate,
                                  String agentUid, String routeUid,
                                  String supplierUid, String branchUid) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);

        // RPT-29: same guard as the Profitability and Sales Summary reports — an inverted range
        // used to return an empty register that read as "no sales".
        if (fromDate == null || toDate == null) {
            throw new IllegalArgumentException("Choose the dates this report should cover.");
        }
        if (toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("The end date cannot be before the start date.");
        }

        CompanyHeader header = loadCompanyHeader(companyId);
        ZoneId zone = ZoneId.of(header.timeZone() != null ? header.timeZone() : DEFAULT_TIME_ZONE);

        // finalised_at is timestamptz; bind OffsetDateTime, not a raw Instant — the PG JDBC driver
        // cannot infer the SQL type for java.time.Instant via JdbcTemplate ("Can't infer the SQL
        // type to use for an instance of java.time.Instant").
        OffsetDateTime from = fromDate.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime to   = toDate.plusDays(1).atStartOfDay(zone).toOffsetDateTime();

        NamedRef agent    = resolveNamedRef("agents",    "display_name", agentUid,    companyId, "Agent");
        NamedRef route    = resolveNamedRef("routes",    "name",         routeUid,    companyId, "Route");
        NamedRef supplier = resolveNamedRef("suppliers", "display_name", supplierUid, companyId, "Supplier");
        NamedRef branch   = resolveNamedRef("branches",  "name",         branchUid,   companyId, "Branch");
        BranchReadScope scope = branchGuard.readScope(principal, companyId,
                branch != null ? branch.id() : null);

        StringBuilder filterSql = new StringBuilder(scope.sql("i.branch_id"));
        List<Object> filterParams = new ArrayList<>();
        if (branch != null) {
            filterSql.append(" AND i.branch_id = ?");
            filterParams.add(branch.id());
        }
        if (agent != null) {
            filterSql.append(" AND i.agent_id = ?");
            filterParams.add(agent.id());
        }
        if (route != null) {
            filterSql.append(" AND i.route_id = ?");
            filterParams.add(route.id());
        }
        if (supplier != null) {
            filterSql.append(" AND p.preferred_supplier_id = ?");
            filterParams.add(supplier.id());
        }

        // The on-hand column follows the branch filter. It used to be company-wide regardless, so a
        // branch-filtered register showed that branch's sales beside the WHOLE company's stock —
        // read at a counter as a stock discrepancy. Only the branch narrows it: agent/route/supplier
        // filter the sales, not where the goods physically are.
        List<SalesReportRowDto> rows = queryRows(companyId, from, to, filterSql.toString(),
                filterParams, branch != null ? branch.id() : null, scope.sql("branch_id"));

        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalDiscount = BigDecimal.ZERO;
        BigDecimal totalVat = BigDecimal.ZERO;
        BigDecimal totalMargin = BigDecimal.ZERO;
        BigDecimal totalAmount = BigDecimal.ZERO;
        // Rows whose cost was never established carry a null margin. They are summed as nothing
        // rather than as zero-cost profit, and counted, so the reader is told the margin total
        // covers only part of the sales rather than being left to assume it covers all of them.
        int marginRowsUnknown = 0;
        for (SalesReportRowDto r : rows) {
            totalQty      = totalQty.add(r.qtySold());
            totalDiscount = totalDiscount.add(r.discount());
            totalVat      = totalVat.add(r.vat());
            totalAmount   = totalAmount.add(r.amount());
            if (r.margin() != null) {
                totalMargin = totalMargin.add(r.margin());
            } else {
                marginRowsUnknown++;
            }
        }
        SalesReportTotalsDto totals = new SalesReportTotalsDto(
                totalQty, totalDiscount, totalVat,
                // No row has a known margin: the total is unknown too, not 0.00.
                marginRowsUnknown > 0 && marginRowsUnknown == rows.size() ? null : totalMargin,
                totalAmount, marginRowsUnknown);

        ReportCompanyHeaderDto companyDto = new ReportCompanyHeaderDto(
                header.name(), header.legalName(),
                header.addressLine1(), header.addressLine2(),
                header.city(), header.region(), header.country(),
                header.contactPhone(), header.contactEmail(),
                header.taxId(), header.vrn());

        return new SalesReportDto(
                companyDto, fromDate.toString(), toDate.toString(),
                supplier != null ? supplier.name() : null,
                agent != null ? agent.name() : null,
                route != null ? route.name() : null,
                header.baseCurrency(),
                rows, totals, Instant.now().toString());
    }

    // -------------------------------------------------------------------------

    private List<SalesReportRowDto> queryRows(Long companyId, OffsetDateTime from, OffsetDateTime to,
                                               String filterSql, List<Object> filterParams,
                                               Long stockBranchId, String stockScopeSql) {
        // Parameter order follows the SQL text: the sold lines, then the POS item returns (ADR-0072)
        // - same company/window/filters - then the stock_on_hand subquery.
        List<Object> mainParams = new ArrayList<>();
        mainParams.add(companyId); // i.company_id
        mainParams.add(from);
        mainParams.add(to);
        mainParams.addAll(filterParams);
        mainParams.add(companyId); // rt.company_id
        mainParams.add(from);
        mainParams.add(to);
        mainParams.addAll(filterParams);
        mainParams.add(companyId); // stock_on_hand subquery
        // Bound twice by design: the predicate is "this branch, or every branch when none was
        // asked for", so the same id is compared and null-checked in one pass.
        mainParams.add(stockBranchId);
        mainParams.add(stockBranchId);

        // Money columns are converted to BASE at the rate stamped on each invoice (BaseCurrencySql):
        // the header says the report is in the company's base currency, and cost of sales below is
        // already base, so a USD line summed at face would be both mislabelled and margined against
        // a TZS cost.
        int baseScale = BaseCurrencySql.baseScale(jdbc, companyId);
        String rate = "i.fx_rate";
        // RPT-02: grouped by product id ONLY and labelled with the product's CURRENT code and name.
        // Grouping by the code/name snapshotted on each line split a product renamed within the
        // window into two rows, and the per-product cost of sale was attached to BOTH, so cost of
        // sales was counted twice. A deleted product falls back to the latest line snapshot.
        // RPT-01 / LSF-11: quantity is summed in the BASE unit (qty_in_base) and the base unit is
        // named, so 7 bottles + 5 crates of 24 reads 127 bottles, not "12".
        // ADR-0072: the register is net of POS item returns, dated by the return (see PosReturnSql).
        // The sold lines and the returned lines are one UNION ALL (returns as negatives) so a product
        // that was only returned in this window still gets its row, and every figure is one SUM.
        String mainSql = """
                SELECT t.product_id                              AS product_id,
                       COALESCE(p.code, MAX(t.product_code))      AS product_code,
                       COALESCE(p.name, MAX(t.product_name))      AS product_name,
                       COALESCE(NULLIF(TRIM(u.symbol), ''), u.code) AS base_unit,
                       p.category                                 AS category,
                       SUM(t.qty)                                 AS qty_sold,
                       SUM(t.discount)                            AS discount,
                       SUM(t.vat)                                 AS vat,
                       SUM(t.net)                                 AS net_sales,
                       SUM(t.gross)                               AS amount,
                       COALESCE(soh.qty, 0)                       AS current_stock
                FROM (
                    SELECT l.product_id AS product_id, l.product_code AS product_code,
                           l.product_name AS product_name, l.qty_in_base AS qty,
                """
                + "           " + BaseCurrencySql.lineDiscountToBase(rate, baseScale) + " AS discount,\n"
                + "           " + BaseCurrencySql.toBase("l.vat_amount", rate, baseScale) + " AS vat,\n"
                + "           " + BaseCurrencySql.toBase("l.net_amount", rate, baseScale) + " AS net,\n"
                + "           " + BaseCurrencySql.grossToBase("l.net_amount", "l.vat_amount", rate,
                        baseScale) + " AS gross\n"
                + """
                    FROM sales_invoice_lines l
                    JOIN sales_invoices i ON i.id = l.invoice_id
                    LEFT JOIN products p ON p.id = l.product_id
                    WHERE i.company_id = ?
                      AND i.status = 'FINALISED'
                      AND i.finalised_at >= ?
                      AND i.finalised_at <  ?
                """ + filterSql + """

                    UNION ALL
                    SELECT l.product_id, l.product_code, l.product_name, -rl.qty_returned_base,
                """
                + "           -" + PosReturnSql.discount(baseScale) + ",\n"
                + "           -" + PosReturnSql.vat(baseScale) + ",\n"
                + "           -" + PosReturnSql.net(baseScale) + ",\n"
                + "           -" + PosReturnSql.gross(baseScale) + "\n"
                + PosReturnSql.RETURNED_FROM
                + """
                    LEFT JOIN products p ON p.id = l.product_id
                    WHERE rt.company_id = ?
                      AND rt.created_at >= ?
                      AND rt.created_at <  ?
                """ + filterSql + """

                ) t
                LEFT JOIN products p ON p.id = t.product_id
                LEFT JOIN units_of_measure u ON u.id = p.base_unit_id
                LEFT JOIN (
                    SELECT product_id, SUM(quantity) AS qty
                    FROM stock_on_hand
                    WHERE company_id = ?
                      AND (CAST(? AS BIGINT) IS NULL OR branch_id = CAST(? AS BIGINT))
                      /*branch-scope*/
                    GROUP BY product_id
                ) soh ON soh.product_id = t.product_id
                GROUP BY t.product_id, p.code, p.name, p.category, u.symbol, u.code, soh.qty
                ORDER BY 2 NULLS LAST
                """;
        mainSql = mainSql.replace("/*branch-scope*/", stockScopeSql);

        List<Object[]> mainRows = jdbc.query(mainSql,
                (rs, rowNum) -> new Object[]{
                        rs.getLong("product_id"),
                        rs.getString("product_code"),
                        rs.getString("product_name"),
                        rs.getBigDecimal("qty_sold"),
                        rs.getBigDecimal("discount"),
                        rs.getBigDecimal("vat"),
                        rs.getBigDecimal("net_sales"),
                        rs.getBigDecimal("amount"),
                        rs.getBigDecimal("current_stock"),
                        rs.getString("base_unit"),
                        rs.getString("category")
                },
                mainParams.toArray());

        Map<Long, Cogs> cogsByProduct = queryCogsByProduct(companyId, from, to, filterSql, filterParams);

        List<SalesReportRowDto> rows = new ArrayList<>(mainRows.size());
        for (Object[] r : mainRows) {
            Long productId          = (Long) r[0];
            BigDecimal netSales     = (BigDecimal) r[6];
            // A SALE_ISSUE movement can exist with a NULL value_amount (product unvalued at sale
            // time), so the map may hold a null against a present key — coalesce to ZERO to keep
            // margin = net (no fabricated cost) rather than NPE on subtract.
            Cogs cogsRow            = cogsByProduct.get(productId);
            BigDecimal cogs         = cogsRow != null && cogsRow.value() != null
                    ? cogsRow.value() : BigDecimal.ZERO;

            // A SALE_ISSUE with value_amount IS NULL means the cost was never established for that
            // product (nothing ever gave it an avg_cost — see InventoryValuationServiceImpl
            // .doCostIssue, which returns null and skips the COGS leg). Subtracting a zero cost
            // there does not produce a conservative margin, it produces the whole sale as profit:
            // the customer reported exactly this ("the margin sometimes seems not correct"), and it
            // is wrong only for the products whose stock was never costed, which is why it looked
            // intermittent. An unknown cost is reported as unknown; it is not worth a confident
            // number that overstates profit.
            boolean costIncomplete  = cogsRow != null && cogsRow.unvaluedMovements() > 0;
            BigDecimal margin       = costIncomplete ? null : netSales.subtract(cogs);

            rows.add(new SalesReportRowDto(
                    (String) r[1],
                    (String) r[2],
                    (BigDecimal) r[8],
                    (BigDecimal) r[3],
                    (BigDecimal) r[4],
                    (BigDecimal) r[5],
                    margin,
                    (BigDecimal) r[7],
                    (String) r[9],
                    (String) r[10]));
        }
        return rows;
    }

    /**
     * Cost-of-sale per product = SUM of the matching SALE_ISSUE movement value across every
     * invoice in the filtered window, less the SALE_REVERSAL value of POS item returns made in it. Services contribute 0: they have no cost.
     * Goods with no cost recorded are counted as unknown (see {@link NoCostSql}).
     *
     * <p>A recipe dish or kit still contributes 0 here: its cost is on the ingredients' movements. The
     * Profitability Report attributes it back to the dish.
     */
    /**
     * Cost of sale for one product, plus how much of it could not be costed at all.
     *
     * @param value             summed cost across the valued movements
     * @param unvaluedMovements SALE_ISSUE rows carrying no value_amount — stock sold before any
     *                          cost was ever established for it. Non-zero means {@code value} is
     *                          an understatement of unknown size, so a margin derived from it
     *                          would overstate profit rather than merely be imprecise.
     */
    private record Cogs(BigDecimal value, long unvaluedMovements) {}

    private Map<Long, Cogs> queryCogsByProduct(Long companyId, OffsetDateTime from, OffsetDateTime to,
                                                String filterSql, List<Object> filterParams) {
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(from);
        params.add(to);
        params.addAll(filterParams);

        String sql = """
                SELECT sm.product_id AS product_id,
                       COALESCE(SUM(ABS(sm.value_amount) * """ + DeliveryInvoiceCostSql.SHARE + """
                       ), 0) AS cogs,
                       COUNT(*) FILTER (WHERE sm.value_amount IS NULL) AS unvalued
                FROM stock_movements sm
                JOIN sales_invoices i ON sm.source_document_uid = """ + DeliveryInvoiceCostSql.ISSUE_DOC_UID + """
                """ + DeliveryInvoiceCostSql.JOINS + """
                LEFT JOIN products p ON p.id = sm.product_id
                WHERE sm.company_id = ?
                  AND sm.movement_type = 'SALE_ISSUE'
                  AND i.status = 'FINALISED'
                  AND i.finalised_at >= ?
                  AND i.finalised_at <  ?
                """ + filterSql + """

                GROUP BY sm.product_id
                """;

        Map<Long, Cogs> result = new HashMap<>();
        jdbc.query(sql,
                rs -> {
                    result.put(rs.getLong("product_id"),
                            new Cogs(rs.getBigDecimal("cogs"), rs.getLong("unvalued")));
                },
                params.toArray());

        // ADR-0072: the cost of goods put back by POS item returns - the SALE_REVERSAL movements
        // PosSaleReturnStockHandler posts at the ORIGINAL issue cost - comes off the product's cost
        // in the month of the return, like its revenue. (Posted when the outbox event is
        // dispatched, a moment after the return.) A reversal with no value means the issue had no
        // cost either, so that product's cost is unknown here too.
        String reversalSql = "SELECT sm.product_id AS product_id,\n"
                + "       COALESCE(SUM(ABS(sm.value_amount)), 0) AS cogs,\n"
                + "       COUNT(*) FILTER (WHERE sm.value_amount IS NULL) AS unvalued\n"
                + PosReturnSql.COST_REVERSAL_FROM
                + "LEFT JOIN products p ON p.id = sm.product_id\n"
                + "WHERE sm.company_id = ?\n"
                + "  AND " + PosReturnSql.COST_REVERSAL_WHERE + "\n"
                + "  AND rt.created_at >= ?\n"
                + "  AND rt.created_at <  ?\n"
                + filterSql + "\n"
                + "GROUP BY sm.product_id";
        jdbc.query(reversalSql,
                rs -> {
                    Long productId = rs.getLong("product_id");
                    Cogs sold = result.get(productId);
                    BigDecimal soldValue = sold == null || sold.value() == null
                            ? BigDecimal.ZERO : sold.value();
                    long soldUnvalued = sold == null ? 0L : sold.unvaluedMovements();
                    result.put(productId, new Cogs(soldValue.subtract(rs.getBigDecimal("cogs")),
                            soldUnvalued + rs.getLong("unvalued")));
                },
                params.toArray());

        // ADR-0093: goods not kept in stock and without a recipe moved nothing, so there is no cost
        // to find. Unknown, never zero.
        NoCostSql.linesByProduct(jdbc, companyId, from, to, filterSql, filterParams)
                .forEach((productId, count) -> result.merge(productId, new Cogs(BigDecimal.ZERO, count),
                        (x, y) -> new Cogs(x.value(), x.unvaluedMovements() + y.unvaluedMovements())));
        return result;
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

    /** Resolve an optional uid filter to (id, display name), scoped to the caller's company. */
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

    // -------------------------------------------------------------------------

    private record NamedRef(Long id, String name) {}

    private record CompanyHeader(String name, String legalName, String taxId, String vrn,
                                  String contactPhone, String contactEmail,
                                  String addressLine1, String addressLine2,
                                  String city, String region, String country,
                                  String timeZone, String baseCurrency) {}
}
