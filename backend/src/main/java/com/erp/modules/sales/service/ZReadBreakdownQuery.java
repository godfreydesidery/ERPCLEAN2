package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.SessionReportDto;
import com.erp.modules.sales.domain.dto.ZReadBreakdownDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only sales sections of a Z-read (summary, categories, departments, team members) for one POS
 * session. Writes nothing.
 *
 * <p>Basis = the Z-read's own {@code totalSalesAmount}: the session's FINALISED invoice lines, less
 * the POS item returns recorded against the session (ADR-0072), in the invoice's face currency — so
 * the net figure here and every grouped list sum back to the total the Z-read already prints.
 * A line's {@code net_amount + vat_amount} is what was actually charged for it, a whole-bill
 * discount already spread over the lines, so the groups add up without any extra allocation.
 */
@Component
@Transactional(readOnly = true)
public class ZReadBreakdownQuery {

    private final JdbcTemplate jdbc;

    public ZReadBreakdownQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Sold lines (+) and returned lines (−) of the session, each with its grouping keys. */
    private static final String LINES = """
            WITH lines AS (
                SELECT i.id AS invoice_id, 1 AS sold,
                       l.net_amount + l.vat_amount AS charged,
                       l.vat_amount AS vat,
            """ + "           " + BaseCurrencySql.lineDiscountFace() + " AS discount,\n" + """
                       p.category AS category,
                       st.name AS station,
                       COALESCE(sv.display_name, cr.display_name) AS member,
                       CASE WHEN sv.id IS NOT NULL THEN sv.id ELSE cr.id END AS member_id,
                       l.product_id AS product_id,
                       l.product_code AS product_code,
                       l.product_name AS product_name,
                       l.unit_name AS unit_name,
                       l.quantity AS qty,
                       ro.id AS order_id,
                       ro.guest_count AS guests
                FROM sales_invoices i
                JOIN sales_invoice_lines l ON l.invoice_id = i.id
                LEFT JOIN products p ON p.id = l.product_id
                LEFT JOIN restaurant_orders ro ON ro.sales_invoice_id = i.id
                LEFT JOIN LATERAL (
                    SELECT s.name FROM restaurant_order_lines rol
                    JOIN prep_stations s ON s.id = rol.prep_station_id
                    WHERE rol.restaurant_order_id = ro.id AND rol.product_id = l.product_id
                    ORDER BY rol.id LIMIT 1) st ON TRUE
                LEFT JOIN app_users sv ON sv.id = COALESCE(ro.served_by, ro.opened_by)
                LEFT JOIN app_users cr ON cr.id = i.created_by
                WHERE i.company_id = ? AND i.pos_session_id = ? AND i.status = 'FINALISED'
                UNION ALL
                SELECT i.id, 0,
                       -(rl.net_amount + rl.vat_amount),
                       -rl.vat_amount,
            """ + "           -ROUND(" + BaseCurrencySql.lineDiscountFace()
            + " * rl.qty_returned / l.quantity, " + BaseCurrencySql.INVOICE_SCALE_SQL + "),\n"
            + """
                       p.category,
                       st.name,
                       COALESCE(sv.display_name, cr.display_name),
                       CASE WHEN sv.id IS NOT NULL THEN sv.id ELSE cr.id END,
                       l.product_id,
                       l.product_code,
                       l.product_name,
                       l.unit_name,
                       -rl.qty_returned,
                       ro.id,
                       ro.guest_count
            """ + PosReturnSql.RETURNED_FROM + """
                LEFT JOIN products p ON p.id = l.product_id
                LEFT JOIN restaurant_orders ro ON ro.sales_invoice_id = i.id
                LEFT JOIN LATERAL (
                    SELECT s.name FROM restaurant_order_lines rol
                    JOIN prep_stations s ON s.id = rol.prep_station_id
                    WHERE rol.restaurant_order_id = ro.id AND rol.product_id = l.product_id
                    ORDER BY rol.id LIMIT 1) st ON TRUE
                LEFT JOIN app_users sv ON sv.id = COALESCE(ro.served_by, ro.opened_by)
                LEFT JOIN app_users cr ON cr.id = i.created_by
                WHERE rt.company_id = ? AND rt.pos_session_id = ?
            )
            """;

    public ZReadBreakdownDto forSession(Long companyId, Long sessionId) {
        Object[] args = {companyId, sessionId, companyId, sessionId};

        BigDecimal[] totals = new BigDecimal[4];
        long[] count = new long[1];
        jdbc.query(LINES + """
                SELECT COALESCE(SUM(charged + discount), 0) AS gross,
                       COALESCE(SUM(discount), 0)           AS discount,
                       COALESCE(SUM(charged), 0)            AS net,
                       COALESCE(SUM(vat), 0)                AS vat,
                       COUNT(DISTINCT invoice_id) FILTER (WHERE sold = 1) AS sales
                FROM lines
                """, rs -> {
            totals[0] = rs.getBigDecimal("gross");
            totals[1] = rs.getBigDecimal("discount");
            totals[2] = rs.getBigDecimal("net");
            totals[3] = rs.getBigDecimal("vat");
            count[0] = rs.getLong("sales");
        }, args);

        // G-29 / POS-G18: voids and returns, counted and valued, so a shift's reversals show.
        Object[] vr = new Object[4];
        jdbc.query(VOIDS_AND_RETURNS, rs -> {
            vr[0] = rs.getLong("void_count");
            vr[1] = rs.getBigDecimal("void_amount");
            vr[2] = rs.getLong("return_count");
            vr[3] = rs.getBigDecimal("return_amount");
        }, args);

        return new ZReadBreakdownDto(totals[0], totals[1], totals[2], totals[3], count[0],
                grouped("COALESCE(NULLIF(TRIM(category), ''), 'Uncategorised')", args),
                grouped("COALESCE(station, 'Unassigned')", args),
                grouped("COALESCE(member, 'Unknown')", args),
                (Long) vr[0], (BigDecimal) vr[1], (Long) vr[2], (BigDecimal) vr[3]);
    }

    /**
     * The session's voided sales (a till reversal, or a back-office void of one of its sales — the
     * Z-read's sales already leave them out) and the POS item returns refunded in it. Binds
     * (company, session) twice.
     */
    private static final String VOIDS_AND_RETURNS = """
            SELECT v.n AS void_count, v.amount AS void_amount,
                   r.n AS return_count, r.amount AS return_amount
            FROM (SELECT COUNT(*) AS n, COALESCE(SUM(i.gross_total_amount), 0) AS amount
                  FROM sales_invoices i
                  WHERE i.company_id = ? AND i.pos_session_id = ? AND i.status = 'VOID') v
            CROSS JOIN
                 (SELECT COUNT(*) AS n, COALESCE(SUM(rt.gross_amount), 0) AS amount
                  FROM pos_sale_returns rt
                  WHERE rt.company_id = ? AND rt.pos_session_id = ?) r
            """;

    /** Net sales and number of sales per {@code keyExpr}, largest first; empty groups dropped. */
    private List<ZReadBreakdownDto.Line> grouped(String keyExpr, Object[] args) {
        List<ZReadBreakdownDto.Line> out = new ArrayList<>();
        jdbc.query(LINES + "SELECT " + keyExpr + " AS name, SUM(charged) AS amount,\n"
                        + "       COUNT(DISTINCT invoice_id) FILTER (WHERE sold = 1) AS sales\n"
                        + "FROM lines GROUP BY 1 HAVING SUM(charged) <> 0\n"
                        + "ORDER BY 2 DESC, 1",
                rs -> {
                    out.add(new ZReadBreakdownDto.Line(rs.getString("name"),
                            rs.getBigDecimal("amount"), rs.getLong("sales")));
                }, args);
        return out;
    }

    /**
     * The items sold in the session, by item and unit: quantity sold less returned, and the amount
     * charged less refunded — the same basis as the Z-read, so the amounts sum to its net sales.
     * Largest amount first. An item fully returned in the session drops out.
     */
    public List<SessionReportDto.Item> items(Long companyId, Long sessionId) {
        Object[] args = {companyId, sessionId, companyId, sessionId};
        return jdbc.query(LINES + """
                SELECT MAX(product_code) AS code, MAX(product_name) AS name, unit_name,
                       SUM(qty) AS qty, SUM(charged) AS amount
                FROM lines
                GROUP BY product_id, unit_name
                HAVING SUM(qty) <> 0 OR SUM(charged) <> 0
                ORDER BY SUM(charged) DESC, MAX(product_name)
                """, (rs, i) -> new SessionReportDto.Item(rs.getString("code"),
                rs.getString("name"), rs.getString("unit_name"),
                rs.getBigDecimal("qty").stripTrailingZeros(), rs.getBigDecimal("amount")), args);
    }

    /**
     * One row per team member (the waiter who served the bill; the cashier for a counter sale), the
     * Z-read's team section with the restaurant columns: bills, average bill, guests, complimentary
     * paid on their bills, and items voided on their orders. Grouped by the user, not the name, so
     * two people with the same name are not merged. Sales sum to the Z-read's net sales.
     */
    public List<SessionReportDto.Waiter> waiters(Long companyId, Long sessionId) {
        Object[] args = {companyId, sessionId, companyId, sessionId};
        return jdbc.query(LINES + """
                , inv AS (
                    SELECT DISTINCT invoice_id, order_id, guests, member_id FROM lines WHERE sold = 1
                ), t AS (
                    SELECT member_id, MAX(COALESCE(member, 'Unknown')) AS name,
                           SUM(charged) AS amount,
                           COUNT(DISTINCT invoice_id) FILTER (WHERE sold = 1) AS bills
                    FROM lines GROUP BY member_id
                )
                SELECT t.name, t.amount, t.bills,
                       COALESCE((SELECT SUM(inv.guests) FROM inv
                                 WHERE inv.member_id IS NOT DISTINCT FROM t.member_id), 0) AS guests,
                       COALESCE((SELECT SUM(p.amount - COALESCE(p.change_amount, 0))
                                 FROM sales_invoice_payments p
                                 JOIN inv ON inv.invoice_id = p.invoice_id
                                 WHERE p.tender_type = 'COMPLIMENTARY'
                                   AND inv.member_id IS NOT DISTINCT FROM t.member_id), 0)
                           AS complimentary,
                       COALESCE((SELECT SUM(rol.quantity) FROM restaurant_order_lines rol
                                 JOIN inv ON inv.order_id = rol.restaurant_order_id
                                 WHERE rol.status = 'VOIDED' AND rol.parent_line_id IS NULL
                                   AND inv.member_id IS NOT DISTINCT FROM t.member_id), 0)
                           AS voided
                FROM t
                WHERE t.amount <> 0 OR t.bills > 0
                ORDER BY t.amount DESC, t.name
                """, (rs, i) -> {
            BigDecimal amount = rs.getBigDecimal("amount");
            long bills = rs.getLong("bills");
            BigDecimal average = bills > 0
                    ? amount.divide(BigDecimal.valueOf(bills), 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            return new SessionReportDto.Waiter(rs.getString("name"), amount, bills, average,
                    rs.getLong("guests"), rs.getBigDecimal("complimentary"),
                    rs.getBigDecimal("voided").stripTrailingZeros());
        }, args);
    }
}
