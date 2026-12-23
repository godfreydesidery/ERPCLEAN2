package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.LeakageFeedDto;
import com.erp.modules.sales.domain.dto.LeakageFeedDto.Event;
import com.erp.modules.sales.domain.dto.LeakageFeedDto.TypeTotal;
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
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Leakage feed (G-29) — one newest-first list of the events an owner watches for leakage, over a
 * date range and branch:
 *
 * <ul>
 *   <li>the till exceptions of {@link CashierExceptionsReportQuery} (the same SQL): voided sales,
 *       returns, discounts, complimentary tenders, cash paid out, till over/short and kitchen
 *       voids;</li>
 *   <li><b>PRICE_CHANGE</b> — a product's price-list price changed (audit {@code PRODUCT.PRICE.SET}
 *       whose previous price is known and differs), a branch price changed or removed (audit
 *       {@code PRODUCT.UPDATE} BRANCH_OVERRIDES / BRANCH_MENU), or a whole price list re-priced
 *       (audit {@code PRICE.MASS_CHANGE});</li>
 *   <li><b>COST_CHANGE</b> — a product's cost changed (audit {@code PRODUCT.UPDATE} carrying
 *       {@code previousCost}; recorded from this release on — earlier edits did not keep the
 *       values);</li>
 *   <li><b>STOCK_WRITE_OFF</b> — a negative stock ADJUSTMENT (manual or a posted count), valued at
 *       the cost it went out at.</li>
 * </ul>
 *
 * <p>Price and cost changes on the company price list are company-wide (no branch): they are shown
 * only to a caller who can read every branch, so a branch-limited manager sees only their branches'
 * events. Price-list price changes recorded before the trail kept the old price are compared with
 * the previous recorded price; for pack prices that is not possible and they are left out.
 *
 * <p>Read-only. Gated like the cashier exceptions report ({@code POS.CASHUP.VIEW}); branch scope
 * follows the report rule ({@link BranchReadGuard}).
 */
@Component
@Transactional(readOnly = true)
public class LeakageFeedQuery {

    static final int EVENT_LIMIT = 2000;
    private static final String DEFAULT_TIME_ZONE = "Africa/Dar_es_Salaam";

    /** Every type the feed can hold, in the order the totals list them. */
    public static final List<String> TYPES = List.of(
            "VOID_SALE", "RETURN", "DISCOUNT", "COMPLIMENTARY", "PAID_OUT", "TILL_OVER",
            "TILL_SHORT", "KITCHEN_VOID", "PRICE_CHANGE", "COST_CHANGE", "STOCK_WRITE_OFF");

    /** Types whose amount is a new price or cost, not a value lost: no total. */
    private static final Set<String> CHANGE_TYPES = Set.of("PRICE_CHANGE", "COST_CHANGE");

    /**
     * The non-till parts. Columns match the till events plus {@code previous_amount}. Parameters,
     * in order: stock (company, from, to); price list (to, company, company, from); branch price
     * (company, from, to); mass change (company, from, to); cost (company, from, to).
     */
    private static final String OTHER_EVENTS = """
            SELECT m.occurred_at AS at, 'STOCK_WRITE_OFF' AS type, m.created_by AS person_id,
                   m.branch_id, COALESCE(pr.code || ' ', '') || COALESCE(pr.name, '')
                       || CASE WHEN m.source_document_type = 'STOCK_COUNT'
                               THEN ' (stock count)' ELSE '' END AS reference,
                   ABS(COALESCE(m.value_amount, m.quantity * m.unit_cost_amount)) AS amount,
                   CAST(NULL AS NUMERIC) AS previous_amount, -m.quantity AS quantity,
                   m.reason_code || COALESCE(': ' || NULLIF(TRIM(m.note), ''), '') AS reason,
                   m.created_by AS actor_id, CAST(NULL AS BIGINT) AS auth_id
            FROM stock_movements m
            LEFT JOIN products pr ON pr.id = m.product_id
            WHERE m.company_id = ? AND m.movement_type = 'ADJUSTMENT' AND m.quantity < 0
              AND m.occurred_at >= ? AND m.occurred_at < ?
            UNION ALL
            SELECT a.at, 'PRICE_CHANGE', a.actor_user_id, CAST(NULL AS BIGINT),
                   COALESCE(pr.code || ' ', '') || pr.name || COALESCE(' - ' || pl.name, '')
                       || CASE WHEN a.detail->>'unit' = 'PACK' THEN ' (pack price)' ELSE '' END,
                   a.new_amount, a.prev_amount, NULL, NULL, a.actor_user_id, NULL
            FROM (
                SELECT x.at, x.actor_user_id, x.target_id, x.detail,
                       CAST(x.detail->>'amount' AS NUMERIC) AS new_amount,
                       CASE WHEN x.detail->>'previousAmount' IS NOT NULL
                                THEN CAST(NULLIF(x.detail->>'previousAmount', '') AS NUMERIC)
                            WHEN COALESCE(x.detail->>'unit', 'BASE') = 'BASE'
                                THEN CAST(LAG(x.detail->>'amount') OVER (
                                    PARTITION BY x.target_id, x.detail->>'priceListUid',
                                                 x.detail->>'unit', x.detail->>'unitUid'
                                    ORDER BY x.at, x.id) AS NUMERIC)
                       END AS prev_amount
                FROM audit_logs x
                WHERE x.action = 'PRODUCT.PRICE.SET' AND x.at < ?
                  AND x.target_id IN (SELECT id FROM products WHERE company_id = ?)
            ) a
            JOIN products pr ON pr.id = a.target_id AND pr.company_id = ?
            LEFT JOIN price_lists pl ON pl.uid = a.detail->>'priceListUid'
                                    AND pl.company_id = pr.company_id
            WHERE a.at >= ? AND a.prev_amount IS NOT NULL AND a.prev_amount <> a.new_amount
            UNION ALL
            SELECT a.at, 'PRICE_CHANGE', a.actor_user_id, b.id,
                   COALESCE(pr.code || ' ', '') || pr.name || ' - branch price',
                   CAST(NULLIF(a.detail->>'branchPrice', 'null') AS NUMERIC),
                   CAST(NULLIF(a.detail->>'previousBranchPrice', 'null') AS NUMERIC), NULL,
                   CASE WHEN NULLIF(a.detail->>'branchPrice', 'null') IS NULL
                        THEN 'Branch price removed; the company price applies' END,
                   a.actor_user_id, NULL
            FROM audit_logs a
            JOIN products pr ON pr.id = a.target_id AND pr.company_id = ?
            JOIN branches b ON b.uid = a.detail->>'branchUid' AND b.company_id = pr.company_id
            WHERE a.action = 'PRODUCT.UPDATE' AND a.target_type = 'products'
              AND a.detail->>'action' IN ('BRANCH_OVERRIDES', 'BRANCH_MENU')
              AND a.at >= ? AND a.at < ?
              AND CAST(NULLIF(a.detail->>'branchPrice', 'null') AS NUMERIC) IS DISTINCT FROM
                  CAST(NULLIF(a.detail->>'previousBranchPrice', 'null') AS NUMERIC)
            UNION ALL
            SELECT a.at, 'PRICE_CHANGE', a.actor_user_id, CAST(NULL AS BIGINT),
                   pl.name || ' - whole price list', NULL, NULL, NULL,
                   CASE WHEN a.detail->>'type' = 'PERCENT'
                        THEN 'Changed by ' || (a.detail->>'value') || '%'
                        ELSE 'Changed by ' || (a.detail->>'value') END
                       || ' on ' || COALESCE(a.detail->>'affected', '?') || ' prices',
                   a.actor_user_id, NULL
            FROM audit_logs a
            JOIN price_lists pl ON pl.id = a.target_id AND pl.company_id = ?
            WHERE a.action = 'PRICE.MASS_CHANGE' AND a.at >= ? AND a.at < ?
            UNION ALL
            SELECT a.at, 'COST_CHANGE', a.actor_user_id, CAST(NULL AS BIGINT),
                   COALESCE(pr.code || ' ', '') || pr.name,
                   CAST(NULLIF(a.detail->>'cost', '') AS NUMERIC),
                   CAST(NULLIF(a.detail->>'previousCost', '') AS NUMERIC), NULL,
                   CASE WHEN NULLIF(a.detail->>'cost', '') IS NULL THEN 'Cost cleared' END,
                   a.actor_user_id, NULL
            FROM audit_logs a
            JOIN products pr ON pr.id = a.target_id AND pr.company_id = ?
            WHERE a.action = 'PRODUCT.UPDATE' AND a.target_type = 'products'
              AND a.detail->>'previousCost' IS NOT NULL
              AND a.at >= ? AND a.at < ?
            """;

    private final JdbcTemplate            jdbc;
    private final ScopeGuard              scopeGuard;
    private final BranchReadGuard         branchGuard;
    private final FulfilmentReportSupport support;

    public LeakageFeedQuery(JdbcTemplate jdbc, ScopeGuard scopeGuard, BranchReadGuard branchGuard,
                            FulfilmentReportSupport support) {
        this.jdbc        = jdbc;
        this.scopeGuard  = scopeGuard;
        this.branchGuard = branchGuard;
        this.support     = support;
    }

    public LeakageFeedDto feed(Long companyId, LocalDate fromDate, LocalDate toDate,
                               String branchUid, String type) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        if (fromDate == null || toDate == null) {
            throw new IllegalArgumentException("Choose the dates this report should cover.");
        }
        if (toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("The end date cannot be before the start date.");
        }
        String typeFilter = type == null || type.isBlank() ? null : type.trim();
        if (typeFilter != null && !TYPES.contains(typeFilter)) {
            throw new IllegalArgumentException("Choose an event type from the list.");
        }

        FulfilmentReportSupport.Company company = support.loadCompany(companyId);
        ZoneId zone = company.zone() != null ? company.zone() : ZoneId.of(DEFAULT_TIME_ZONE);
        OffsetDateTime from = fromDate.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime to   = toDate.plusDays(1).atStartOfDay(zone).toOffsetDateTime();

        FulfilmentReportSupport.Ref branch =
                support.resolve("branches", "name", branchUid, companyId, "Branch");
        BranchReadScope scope =
                branchGuard.readScope(principal, companyId, branch != null ? branch.id() : null);
        // Company-wide changes (no branch) belong to no branch, so only a caller who may read
        // every branch sees them — also when that caller narrows to one branch, which they affect.
        boolean companyWide = branch == null
                ? scope.everyBranchOfCompany()
                : branchGuard.readScope(principal, companyId, null).everyBranchOfCompany();

        List<Object> params = new ArrayList<>();
        for (int i = 0; i < CashierExceptionsReportQuery.EVENT_PARTS; i++) {
            params.add(companyId);
            params.add(from);
            params.add(to);
        }
        params.addAll(List.of(companyId, from, to));                 // stock write-offs
        params.addAll(List.of(to, companyId, companyId, from));      // price-list prices
        params.addAll(List.of(companyId, from, to));                 // branch prices
        params.addAll(List.of(companyId, from, to));                 // mass change
        params.addAll(List.of(companyId, from, to));                 // cost

        StringBuilder branchSql = new StringBuilder(scope.sql("e.branch_id"));
        if (branch != null) {
            branchSql.append(" AND e.branch_id = ?");
            params.add(branch.id());
        }
        StringBuilder where = new StringBuilder(companyWide
                ? " AND (e.branch_id IS NULL OR (TRUE" + branchSql + "))"
                : " AND e.branch_id IS NOT NULL" + branchSql);
        if (typeFilter != null) {
            where.append(" AND e.type = ?");
            params.add(typeFilter);
        }

        String cte = "WITH e AS (\n"
                + "SELECT t.at, t.type, t.cashier_id AS person_id, t.branch_id, t.reference,"
                + " t.amount, CAST(NULL AS NUMERIC) AS previous_amount, t.quantity, t.reason,"
                + " t.actor_id, t.auth_id\nFROM (" + CashierExceptionsReportQuery.EVENTS + ") t\n"
                + "UNION ALL\n" + OTHER_EVENTS + ")\n";
        Object[] args = params.toArray();

        Map<String, long[]> counts = new HashMap<>();
        Map<String, BigDecimal> amounts = new HashMap<>();
        jdbc.query(cte + "SELECT e.type, COUNT(*) AS n, SUM(e.amount) AS amount FROM e WHERE TRUE"
                + where + " GROUP BY e.type", rs -> {
            counts.put(rs.getString("type"), new long[] {rs.getLong("n")});
            amounts.put(rs.getString("type"), rs.getBigDecimal("amount"));
        }, args);
        List<TypeTotal> totals = new ArrayList<>();
        long matched = 0;
        for (String t : TYPES) {
            long[] n = counts.get(t);
            if (n != null) {
                matched += n[0];
                BigDecimal amount = amounts.get(t);
                totals.add(new TypeTotal(t, n[0], CHANGE_TYPES.contains(t) ? null
                        : amount != null ? amount : BigDecimal.ZERO));
            }
        }

        List<Event> events = jdbc.query(cte + """
                SELECT e.at, e.type, e.branch_id, pu.display_name AS person_name,
                       b.name AS branch_name, e.reference, e.amount, e.previous_amount,
                       e.quantity, e.reason,
                       CASE WHEN e.actor_id IS DISTINCT FROM e.person_id
                            THEN au.display_name END AS actor_name,
                       ap.display_name AS authorised_by
                FROM e
                LEFT JOIN app_users pu ON pu.id = e.person_id
                LEFT JOIN app_users au ON au.id = e.actor_id
                LEFT JOIN app_users ap ON ap.id = e.auth_id
                LEFT JOIN branches b   ON b.id = e.branch_id
                WHERE TRUE""" + where + "\nORDER BY e.at DESC, e.type, e.reference\nLIMIT "
                + EVENT_LIMIT, (rs, n) -> new Event(
                rs.getObject("at", OffsetDateTime.class).toInstant().toString(),
                rs.getString("type"),
                nameOrUnknown(rs.getString("person_name")),
                rs.getObject("branch_id") == null ? BranchReadScope.ALL_BRANCHES
                        : rs.getString("branch_name"),
                rs.getString("reference"),
                rs.getBigDecimal("amount"),
                rs.getBigDecimal("previous_amount"),
                stripped(rs.getBigDecimal("quantity")),
                rs.getString("reason"),
                rs.getString("actor_name"),
                rs.getString("authorised_by")), args);

        return new LeakageFeedDto(company.header(), fromDate.toString(), toDate.toString(),
                scope.label(), typeFilter, totals, events, EVENT_LIMIT, matched > events.size(),
                Instant.now().toString());
    }

    private static BigDecimal stripped(BigDecimal v) {
        return v != null ? v.stripTrailingZeros() : null;
    }

    private static String nameOrUnknown(String name) {
        return name != null ? name : "(not recorded)";
    }
}
