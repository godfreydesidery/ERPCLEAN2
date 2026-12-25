package com.erp.modules.reporting.service;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The raw inputs of the forward cash forecast (G-60), read with scalar SQL so the reporting module
 * imports no other module's entity. Every read is filtered by {@code company_id} first and then by
 * the caller's branch scope; nothing here decides what the caller may see — that is
 * {@link StatementScopeResolver}'s job, done before any of these run.
 *
 * <p>Amounts are in the company's base currency: open items by their {@code base_outstanding_amount}
 * (maintained on every payment and credit, at the rate booked on the document), falling back to the
 * face amount times the booked rate when a row predates that column.
 */
@Component
@Transactional(readOnly = true)
public class CashForecastQuery {

    /** Open customer invoices, as the AR ageing reads them. */
    private static final String AR_OPEN = "status IN ('OPEN','PARTIAL')";
    /** Open supplier bills, as the AP ageing and the payment run read them. */
    private static final String AP_OPEN = "status IN ('MATCHED','APPROVED','PARTIALLY_PAID')";

    private static final String AR_BASE =
            "COALESCE(base_outstanding_amount, outstanding_amount * fx_rate)";
    private static final String AP_BASE =
            "COALESCE(base_outstanding_amount, outstanding_amount * fx_rate)";

    private final JdbcTemplate jdbc;

    public CashForecastQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** An amount falling on one date, and how many documents or occurrences make it up. */
    public record DatedAmount(LocalDate date, BigDecimal amount, int count) {}

    /** A total and its document count. */
    public record Total(BigDecimal amount, int count) {
        static final Total ZERO = new Total(BigDecimal.ZERO, 0);
    }

    /** One payroll run as the forecast needs it. */
    public record PayrollRunRow(int year, int month, LocalDate payDate, String status,
                                BigDecimal netTotal) {}

    /** One active standing order and its value per occurrence (base-currency lines only). */
    public record StandingOrderRow(LocalDate nextRunDate, LocalDate endDate, String frequency,
                                   int occurrencesGenerated, Integer maxOccurrences,
                                   String currency, BigDecimal valuePerRun) {}

    // -------------------------------------------------------------------------
    // Customer invoices (AR)
    // -------------------------------------------------------------------------

    /** Undisputed open customer invoices due on or before {@code until}, by due date. */
    public List<DatedAmount> receivablesDueBy(Long companyId, StatementScope scope, LocalDate until) {
        List<Object> params = new ArrayList<>(List.of(companyId, Date.valueOf(until)));
        String sql = "SELECT due_date, SUM(" + AR_BASE + "), COUNT(*) FROM ar_invoices"
                + " WHERE company_id = ? AND " + AR_OPEN + " AND NOT disputed AND due_date <= ?"
                + branchSql(scope, "branch_id", params)
                + " GROUP BY due_date ORDER BY due_date";
        return dated(sql, params);
    }

    /** Undisputed open customer invoices due after {@code after} — context only. */
    public Total receivablesDueAfter(Long companyId, StatementScope scope, LocalDate after) {
        List<Object> params = new ArrayList<>(List.of(companyId, Date.valueOf(after)));
        return total("SELECT SUM(" + AR_BASE + "), COUNT(*) FROM ar_invoices"
                + " WHERE company_id = ? AND " + AR_OPEN + " AND NOT disputed AND due_date > ?"
                + branchSql(scope, "branch_id", params), params);
    }

    /** Open customer invoices in dispute — not counted on to be collected. */
    public Total receivablesDisputed(Long companyId, StatementScope scope) {
        List<Object> params = new ArrayList<>(List.of(companyId));
        return total("SELECT SUM(" + AR_BASE + "), COUNT(*) FROM ar_invoices"
                + " WHERE company_id = ? AND " + AR_OPEN + " AND disputed"
                + branchSql(scope, "branch_id", params), params);
    }

    // -------------------------------------------------------------------------
    // Supplier bills (AP)
    // -------------------------------------------------------------------------

    /** Open supplier bills due on or before {@code until}, by due date. */
    public List<DatedAmount> payablesDueBy(Long companyId, StatementScope scope, LocalDate until) {
        List<Object> params = new ArrayList<>(List.of(companyId, Date.valueOf(until)));
        String sql = "SELECT due_date, SUM(" + AP_BASE + "), COUNT(*) FROM supplier_bills"
                + " WHERE company_id = ? AND " + AP_OPEN + " AND due_date <= ?"
                + branchSql(scope, "branch_id", params)
                + " GROUP BY due_date ORDER BY due_date";
        return dated(sql, params);
    }

    /** Open supplier bills due after {@code after} — context only. */
    public Total payablesDueAfter(Long companyId, StatementScope scope, LocalDate after) {
        List<Object> params = new ArrayList<>(List.of(companyId, Date.valueOf(after)));
        return total("SELECT SUM(" + AP_BASE + "), COUNT(*) FROM supplier_bills"
                + " WHERE company_id = ? AND " + AP_OPEN + " AND due_date > ?"
                + branchSql(scope, "branch_id", params), params);
    }

    /**
     * Bills on hold (a price or quantity variance not yet accepted). Not yet a payable in the
     * ledger, so not in the weekly figures — listed because they may still have to be paid.
     */
    public Total payablesHeld(Long companyId, StatementScope scope) {
        List<Object> params = new ArrayList<>(List.of(companyId));
        return total("SELECT SUM(" + AP_BASE + "), COUNT(*) FROM supplier_bills"
                + " WHERE company_id = ? AND status = 'HELD'"
                + branchSql(scope, "branch_id", params), params);
    }

    // -------------------------------------------------------------------------
    // Payroll and standing orders
    // -------------------------------------------------------------------------

    /** Every payroll run that is not reversed, newest period first. */
    public List<PayrollRunRow> payrollRuns(Long companyId, StatementScope scope) {
        List<Object> params = new ArrayList<>(List.of(companyId));
        String sql = "SELECT period_year, period_month, pay_date, status, net_total FROM payroll_runs"
                + " WHERE company_id = ? AND status <> 'REVERSED'"
                + branchSql(scope, "branch_id", params)
                + " ORDER BY period_year DESC, period_month DESC, pay_date DESC";
        return jdbc.query(sql, (rs, n) -> new PayrollRunRow(
                rs.getInt(1), rs.getInt(2), rs.getDate(3).toLocalDate(), rs.getString(4),
                nz(rs.getBigDecimal(5))), params.toArray());
    }

    /**
     * Active standing orders that run on or before {@code until}, each valued at its order lines'
     * price (lines in the order's own currency).
     */
    public List<StandingOrderRow> standingOrders(Long companyId, StatementScope scope,
                                                 LocalDate until) {
        List<Object> params = new ArrayList<>(List.of(companyId, Date.valueOf(until)));
        String sql = """
                SELECT so.next_run_date, so.end_date, so.frequency,
                       COALESCE(so.occurrences_generated, 0), so.max_occurrences, so.currency,
                       COALESCE((SELECT SUM(l.qty * l.unit_price_amount)
                                 FROM standing_order_lines l
                                 WHERE l.standing_order_id = so.id
                                   AND l.company_id = so.company_id
                                   AND l.currency = so.currency), 0)
                FROM standing_orders so
                WHERE so.company_id = ? AND so.status = 'ACTIVE' AND so.next_run_date <= ?
                """ + branchSql(scope, "so.branch_id", params);
        return jdbc.query(sql, (rs, n) -> new StandingOrderRow(
                rs.getDate(1).toLocalDate(),
                rs.getDate(2) != null ? rs.getDate(2).toLocalDate() : null,
                rs.getString(3), rs.getInt(4),
                (Integer) rs.getObject(5), rs.getString(6), nz(rs.getBigDecimal(7))),
                params.toArray());
    }

    // -------------------------------------------------------------------------

    /**
     * The scope as a SQL predicate on {@code column}. Bound for a single branch; inlined for a set
     * — those ids are {@code Long}s read back from {@code user_branch}, never caller text.
     */
    static String branchSql(StatementScope scope, String column, List<Object> params) {
        if (scope == null || scope.isCompanyWide()) {
            return "";
        }
        if (scope.unassignedOnly()) {
            return " AND " + column + " IS NULL";
        }
        if (scope.branchIds() != null) {
            if (scope.branchIds().isEmpty()) {
                return " AND 1 = 0";
            }
            return " AND " + column + " IN (" + scope.branchIds().stream()
                    .map(String::valueOf).collect(Collectors.joining(", ")) + ")";
        }
        params.add(scope.branchId());
        return " AND " + column + " = ?";
    }

    private List<DatedAmount> dated(String sql, List<Object> params) {
        return jdbc.query(sql, (rs, n) -> new DatedAmount(
                rs.getDate(1).toLocalDate(), nz(rs.getBigDecimal(2)), rs.getInt(3)),
                params.toArray());
    }

    private Total total(String sql, List<Object> params) {
        List<Total> rows = jdbc.query(sql,
                (rs, n) -> new Total(nz(rs.getBigDecimal(1)), rs.getInt(2)), params.toArray());
        return rows.isEmpty() ? Total.ZERO : rows.get(0);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
