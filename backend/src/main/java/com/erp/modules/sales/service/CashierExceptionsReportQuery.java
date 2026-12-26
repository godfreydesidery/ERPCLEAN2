package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.CashierExceptionsReportDto;
import com.erp.modules.sales.domain.dto.CashierExceptionsReportDto.CashierRef;
import com.erp.modules.sales.domain.dto.CashierExceptionsReportDto.Event;
import com.erp.modules.sales.domain.dto.CashierExceptionsReportDto.Row;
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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cashier exceptions (G-29) — the till events an owner watches for leakage, per cashier:
 *
 * <ul>
 *   <li><b>VOID_SALE</b> — a POS sale voided in the period ({@code voided_at}); its gross total.</li>
 *   <li><b>RETURN</b> — a POS item return (ADR-0072) paid from the drawer; the cash refunded.</li>
 *   <li><b>DISCOUNT</b> — a finalised POS sale with anything taken off its lines (line amount,
 *       line percentage or whole-bill discount; {@link BaseCurrencySql#lineDiscountFace()}).</li>
 *   <li><b>COMPLIMENTARY</b> — the COMPLIMENTARY tender on a finalised POS sale.</li>
 *   <li><b>PAID_OUT</b> — cash paid out of the drawer (refund payouts are the returns above).</li>
 *   <li><b>TILL_OVER / TILL_SHORT</b> — a session closed in the period with a counted-cash variance.</li>
 *   <li><b>KITCHEN_VOID</b> — a restaurant order line voided after it was sent (quantity only).</li>
 * </ul>
 *
 * <p>Till events belong to the cashier of the POS session they happened in (the drawer's owner);
 * who actually pressed the button, and any approving supervisor, are shown on each event. A kitchen
 * void belongs to the person who voided it. Lines removed from a basket before payment are not
 * recorded anywhere, so they cannot appear here.
 *
 * <p>Read-only. Gated like the cash-up ({@code POS.CASHUP.VIEW}); branch scope follows the report
 * rule ({@link BranchReadGuard}).
 */
@Component
@Transactional(readOnly = true)
public class CashierExceptionsReportQuery {

    static final int EVENT_LIMIT = 2000;
    private static final String DEFAULT_TIME_ZONE = "Africa/Dar_es_Salaam";

    private final JdbcTemplate            jdbc;
    private final ScopeGuard              scopeGuard;
    private final BranchReadGuard         branchGuard;
    private final FulfilmentReportSupport support;

    public CashierExceptionsReportQuery(JdbcTemplate jdbc, ScopeGuard scopeGuard,
                                        BranchReadGuard branchGuard,
                                        FulfilmentReportSupport support) {
        this.jdbc        = jdbc;
        this.scopeGuard  = scopeGuard;
        this.branchGuard = branchGuard;
        this.support     = support;
    }

    /**
     * Every till exception of the company in the period, as rows of one union. Shared with the
     * leakage feed ({@link LeakageFeedQuery}); each part binds (company, from, to).
     */
    static final String EVENTS = """
            SELECT i.voided_at AS at, 'VOID_SALE' AS type, s.cashier_id, s.branch_id,
                   i.invoice_number AS reference, i.gross_total_amount AS amount,
                   CAST(NULL AS NUMERIC) AS quantity, i.void_reason AS reason,
                   i.voided_by AS actor_id, CAST(NULL AS BIGINT) AS auth_id
            FROM sales_invoices i
            JOIN pos_sessions s ON s.id = i.pos_session_id
            WHERE i.company_id = ? AND i.status = 'VOID'
              AND i.voided_at >= ? AND i.voided_at < ?
            UNION ALL
            SELECT r.created_at, 'RETURN', s.cashier_id, s.branch_id,
                   r.return_no || COALESCE(' (' || ri.invoice_number || ')', ''), r.gross_amount,
                   NULL, r.reason, r.created_by, r.authorised_by
            FROM pos_sale_returns r
            JOIN pos_sessions s ON s.id = r.pos_session_id
            LEFT JOIN sales_invoices ri ON ri.id = r.sales_invoice_id
            WHERE r.company_id = ? AND r.created_at >= ? AND r.created_at < ?
            UNION ALL
            SELECT i.finalised_at, 'DISCOUNT', s.cashier_id, s.branch_id,
                   i.invoice_number, d.amount, NULL, NULL, NULL, d.auth_id
            FROM sales_invoices i
            JOIN pos_sessions s ON s.id = i.pos_session_id
            JOIN LATERAL (
                SELECT SUM(%s) AS amount, MAX(l.discount_authorised_by) AS auth_id
                FROM sales_invoice_lines l WHERE l.invoice_id = i.id) d ON d.amount > 0
            WHERE i.company_id = ? AND i.status = 'FINALISED'
              AND i.finalised_at >= ? AND i.finalised_at < ?
            UNION ALL
            SELECT p.received_at, 'COMPLIMENTARY', s.cashier_id, s.branch_id,
                   i.invoice_number, p.amount - COALESCE(p.change_amount, 0), NULL, p.reference,
                   p.received_by, NULL
            FROM sales_invoice_payments p
            JOIN sales_invoices i ON i.id = p.invoice_id
            JOIN pos_sessions s ON s.id = i.pos_session_id
            WHERE p.company_id = ? AND i.status = 'FINALISED' AND p.tender_type = 'COMPLIMENTARY'
              AND p.received_at >= ? AND p.received_at < ?
            UNION ALL
            SELECT po.created_at, 'PAID_OUT', s.cashier_id, s.branch_id,
                   s.session_number, po.amount, NULL, po.reason, po.created_by, NULL
            FROM pos_session_payouts po
            JOIN pos_sessions s ON s.id = po.pos_session_id
            WHERE po.company_id = ? AND po.payout_type = 'PAID_OUT'
              AND po.created_at >= ? AND po.created_at < ?
            UNION ALL
            SELECT s.closed_at,
                   CASE WHEN s.variance_amount > 0 THEN 'TILL_OVER' ELSE 'TILL_SHORT' END,
                   s.cashier_id, s.branch_id, s.session_number, ABS(s.variance_amount), NULL,
                   s.notes, NULL, NULL
            FROM pos_sessions s
            WHERE s.company_id = ? AND s.variance_amount IS NOT NULL AND s.variance_amount <> 0
              AND s.closed_at >= ? AND s.closed_at < ?
            UNION ALL
            SELECT rol.voided_at, 'KITCHEN_VOID', rol.voided_by, rol.branch_id,
                   COALESCE(pr.code || ' ', '') || COALESCE(pr.name, ''), NULL, rol.quantity,
                   rol.void_reason, NULL, rol.void_authorised_by
            FROM restaurant_order_lines rol
            LEFT JOIN products pr ON pr.id = rol.product_id
            WHERE rol.company_id = ? AND rol.status = 'VOIDED'
              AND rol.voided_at >= ? AND rol.voided_at < ?
            """.formatted(BaseCurrencySql.manualDiscountFace());

    static final int EVENT_PARTS = 7;

    public CashierExceptionsReportDto report(Long companyId, LocalDate fromDate, LocalDate toDate,
                                             String branchUid, String cashierUid) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        if (fromDate == null || toDate == null) {
            throw new IllegalArgumentException("Choose the dates this report should cover.");
        }
        if (toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("The end date cannot be before the start date.");
        }

        FulfilmentReportSupport.Company company = support.loadCompany(companyId);
        ZoneId zone = company.zone() != null ? company.zone() : ZoneId.of(DEFAULT_TIME_ZONE);
        OffsetDateTime from = fromDate.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime to   = toDate.plusDays(1).atStartOfDay(zone).toOffsetDateTime();

        FulfilmentReportSupport.Ref branch =
                support.resolve("branches", "name", branchUid, companyId, "Branch");
        BranchReadScope scope =
                branchGuard.readScope(principal, companyId, branch != null ? branch.id() : null);
        Long cashierId = resolveCashier(cashierUid, companyId);

        List<Object> params = new ArrayList<>();
        for (int i = 0; i < EVENT_PARTS; i++) {
            params.add(companyId);
            params.add(from);
            params.add(to);
        }
        StringBuilder filter = new StringBuilder(scope.sql("e.branch_id"));
        if (branch != null) {
            filter.append(" AND e.branch_id = ?");
            params.add(branch.id());
        }

        String sql = "WITH e AS (" + EVENTS + ")\n" + """
                SELECT e.at, e.type, e.cashier_id, cu.uid AS cashier_uid,
                       cu.display_name AS cashier_name, b.name AS branch_name, e.reference,
                       e.amount, e.quantity, e.reason,
                       CASE WHEN e.actor_id IS DISTINCT FROM e.cashier_id
                            THEN au.display_name END AS actor_name,
                       ap.display_name AS authorised_by
                FROM e
                LEFT JOIN app_users cu ON cu.id = e.cashier_id
                LEFT JOIN app_users au ON au.id = e.actor_id
                LEFT JOIN app_users ap ON ap.id = e.auth_id
                LEFT JOIN branches b   ON b.id = e.branch_id
                WHERE TRUE""" + filter + """

                ORDER BY e.at DESC, e.type, e.reference
                """;

        List<Raw> all = jdbc.query(sql, (rs, n) -> new Raw(
                rs.getObject("cashier_id") != null ? rs.getLong("cashier_id") : null,
                rs.getString("cashier_uid"),
                rs.getString("cashier_name"),
                new Event(
                        rs.getObject("at", OffsetDateTime.class).toInstant().toString(),
                        rs.getString("type"),
                        nameOrUnknown(rs.getString("cashier_name")),
                        rs.getString("branch_name"),
                        rs.getString("reference"),
                        rs.getBigDecimal("amount"),
                        rs.getBigDecimal("quantity"),
                        rs.getString("reason"),
                        rs.getString("actor_name"),
                        rs.getString("authorised_by"))),
                params.toArray());

        // The picker lists everyone with an exception in the period and branch, whatever the
        // cashier filter says.
        Map<String, CashierRef> cashiers = new TreeMap<>();
        for (Raw r : all) {
            if (r.cashierUid() != null) {
                cashiers.putIfAbsent(nameOrUnknown(r.cashierName()) + '|' + r.cashierUid(),
                        new CashierRef(r.cashierUid(), nameOrUnknown(r.cashierName())));
            }
        }

        List<Raw> chosen = cashierId == null ? all
                : all.stream().filter(r -> cashierId.equals(r.cashierId())).toList();

        Map<String, Acc> byCashier = new LinkedHashMap<>();
        Acc total = new Acc(null, null);
        for (Raw r : chosen) {
            byCashier.computeIfAbsent(Objects.toString(r.cashierUid(), ""),
                            k -> new Acc(r.cashierUid(), nameOrUnknown(r.cashierName())))
                    .add(r.event());
            total.add(r.event());
        }
        List<Row> rows = byCashier.values().stream()
                .sorted(Comparator.comparing((Acc a) -> a.name, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(a -> Objects.toString(a.uid, "")))
                .map(Acc::toRow)
                .toList();

        List<Event> events = chosen.stream().limit(EVENT_LIMIT).map(Raw::event).toList();
        return new CashierExceptionsReportDto(company.header(),
                fromDate.toString(), toDate.toString(),
                branch != null ? branch.name() : null,
                cashierId != null ? cashierName(cashierId) : null,
                rows, total.toRow(), events, EVENT_LIMIT, chosen.size() > EVENT_LIMIT,
                List.copyOf(cashiers.values()), Instant.now().toString());
    }

    /**
     * A cashier filter is resolved WITHIN the company: the user must be a member of it or have run
     * a till in it. An unknown or foreign uid is a 404, never a filter that silently shows nothing.
     */
    private Long resolveCashier(String uid, Long companyId) {
        if (uid == null || uid.isBlank()) {
            return null;
        }
        List<Long> found = jdbc.query("""
                SELECT u.id FROM app_users u
                WHERE u.uid = ?
                  AND (EXISTS (SELECT 1 FROM user_company uc
                               WHERE uc.user_id = u.id AND uc.company_id = ?)
                       OR EXISTS (SELECT 1 FROM pos_sessions s
                                  WHERE s.cashier_id = u.id AND s.company_id = ?))
                """, (rs, n) -> rs.getLong("id"), uid.trim(), companyId, companyId);
        if (found.isEmpty()) {
            throw NotFoundException.of("Cashier", uid);
        }
        return found.get(0);
    }

    private String cashierName(Long id) {
        return nameOrUnknown(jdbc.queryForObject(
                "SELECT display_name FROM app_users WHERE id = ?", String.class, id));
    }

    private static String nameOrUnknown(String name) {
        return name != null ? name : "(not recorded)";
    }

    private record Raw(Long cashierId, String cashierUid, String cashierName, Event event) {}

    /** Running totals for one cashier. */
    private static final class Acc {
        final String uid;
        final String name;
        final Map<String, long[]>     counts  = new TreeMap<>();
        final Map<String, BigDecimal> amounts = new TreeMap<>();

        Acc(String uid, String name) {
            this.uid  = uid;
            this.name = name;
        }

        void add(Event e) {
            counts.computeIfAbsent(e.type(), k -> new long[1])[0]++;
            if (e.amount() != null) {
                amounts.merge(e.type(), e.amount(), BigDecimal::add);
            }
        }

        long count(String type) {
            long[] c = counts.get(type);
            return c != null ? c[0] : 0;
        }

        BigDecimal amount(String type) {
            return amounts.getOrDefault(type, BigDecimal.ZERO);
        }

        Row toRow() {
            return new Row(uid, name,
                    count("VOID_SALE"), amount("VOID_SALE"),
                    count("RETURN"), amount("RETURN"),
                    count("DISCOUNT"), amount("DISCOUNT"),
                    count("COMPLIMENTARY"), amount("COMPLIMENTARY"),
                    count("PAID_OUT"), amount("PAID_OUT"),
                    count("TILL_OVER"), amount("TILL_OVER"),
                    count("TILL_SHORT"), amount("TILL_SHORT"),
                    count("KITCHEN_VOID"));
        }
    }
}
