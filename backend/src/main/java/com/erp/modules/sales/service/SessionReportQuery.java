package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.SessionReportDto;
import com.erp.modules.sales.domain.dto.SessionSearchRowDto;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.BranchReadScope;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only queries behind the Session Report: finding sessions, and the bills left open at the
 * branch when a session closed. Writes nothing.
 *
 * <p>Branch scope is the reports' one rule ({@link BranchReadGuard}): root and company-wide grants
 * see every branch, everyone else only the branches they are assigned to.
 */
@Component
@Transactional(readOnly = true)
public class SessionReportQuery {

    /** Longest search window, so an open-ended search cannot scan years of sessions. */
    static final int MAX_DAYS = 366;

    private final JdbcTemplate     jdbc;
    private final BranchReadGuard  branchGuard;
    private final CompanyCalendar  calendar;
    private final ScopeGuard       scopeGuard;
    private final PermissionResolver permissions;

    public SessionReportQuery(JdbcTemplate jdbc, BranchReadGuard branchGuard,
                              CompanyCalendar calendar, ScopeGuard scopeGuard,
                              PermissionResolver permissions) {
        this.jdbc        = jdbc;
        this.branchGuard = branchGuard;
        this.calendar    = calendar;
        this.scopeGuard  = scopeGuard;
        this.permissions = permissions;
    }

    /** The search filters; every one optional except the dates. */
    public record Search(LocalDate fromDate, LocalDate toDate, String branchUid, String tillUid,
                         PosSessionStatus status, String text) {}

    /**
     * Sessions that were open at any time between {@code fromDate} and {@code toDate} (inclusive,
     * company business dates) — so a shift that ran past midnight is found from either day. Newest
     * first. {@code text} matches the session number, the till or the cashier.
     */
    public Page<SessionSearchRowDto> search(Long companyId, Search s, int page, int size) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        if (s.fromDate() == null || s.toDate() == null) {
            throw new IllegalArgumentException("Choose the dates to search.");
        }
        if (s.toDate().isBefore(s.fromDate())) {
            throw new IllegalArgumentException("The end date is before the start date.");
        }
        if (s.fromDate().plusDays(MAX_DAYS).isBefore(s.toDate())) {
            throw new IllegalArgumentException("Search at most one year at a time.");
        }
        int pageSize = Math.max(1, Math.min(size, 100));
        int pageNo = Math.max(0, page);

        Long branchId = null;
        if (s.branchUid() != null && !s.branchUid().isBlank()) {
            List<Long> found = jdbc.queryForList(
                    "SELECT id FROM branches WHERE uid = ? AND company_id = ?", Long.class,
                    s.branchUid().trim(), companyId);
            if (found.isEmpty()) {
                throw NotFoundException.of("Branch", s.branchUid());
            }
            branchId = found.get(0);
        }
        BranchReadScope scope = branchGuard.readScope(principal, companyId, branchId);

        StringBuilder where = new StringBuilder("""
                WHERE s.company_id = ?
                  AND s.opened_at < ?
                  AND (s.closed_at IS NULL OR s.closed_at >= ?)
                """);
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(Timestamp.from(calendar.endOfDayExclusive(companyId, s.toDate())));
        params.add(Timestamp.from(calendar.startOfDay(companyId, s.fromDate())));
        where.append(scope.sql("s.branch_id"));
        if (branchId != null) {
            where.append(" AND s.branch_id = ?");
            params.add(branchId);
        }
        if (s.tillUid() != null && !s.tillUid().isBlank()) {
            where.append(" AND t.uid = ?");
            params.add(s.tillUid().trim());
        }
        if (s.status() != null) {
            where.append(" AND s.status = ?");
            params.add(s.status().name());
        }
        if (s.text() != null && !s.text().isBlank()) {
            where.append(" AND (s.session_number ILIKE ? OR t.name ILIKE ? OR u.display_name ILIKE ?)");
            String like = "%" + s.text().trim().replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%";
            params.add(like);
            params.add(like);
            params.add(like);
        }

        String from = """
                FROM pos_sessions s
                JOIN pos_tills t ON t.id = s.pos_till_id
                JOIN branches b ON b.id = s.branch_id
                LEFT JOIN app_users u ON u.id = s.cashier_id
                """;
        // The WHERE text ends on a placeholder or a bracket: always follow it with a line break.
        Long total = jdbc.queryForObject("SELECT COUNT(*) " + from + where + "\n", Long.class,
                params.toArray());

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(pageSize);
        pageParams.add((long) pageNo * pageSize);
        // Someone who counts blind does not see an unsettled shift's takings (#563 P7).
        boolean seesTakings = permissions.hasPermission(principal,
                PosSessionServiceImpl.PAYOUT_APPROVAL_PERMISSION, System.currentTimeMillis());
        // Sales = the Z-read total: paid sales less the item returns recorded in the session.
        List<SessionSearchRowDto> rows = jdbc.query("""
                SELECT s.uid, s.session_number, s.status, b.name AS branch_name, t.name AS till_name,
                       u.display_name AS cashier_name, s.opened_at, s.closed_at,
                       COALESCE(inv.amount, 0) - COALESCE(ret.amount, 0) AS sales,
                       COALESCE(inv.cnt, 0) AS sales_count
                """ + from + """
                LEFT JOIN LATERAL (
                    SELECT SUM(i.gross_total_amount) AS amount, COUNT(*) AS cnt
                    FROM sales_invoices i
                    WHERE i.pos_session_id = s.id AND i.status = 'FINALISED') inv ON TRUE
                LEFT JOIN LATERAL (
                    SELECT SUM(r.gross_amount) AS amount
                    FROM pos_sale_returns r WHERE r.pos_session_id = s.id) ret ON TRUE
                """ + where + "\n" + """
                ORDER BY s.opened_at DESC, s.id DESC
                LIMIT ? OFFSET ?
                """, (rs, i) -> new SessionSearchRowDto(
                rs.getString("uid"), rs.getString("session_number"),
                PosSessionStatus.valueOf(rs.getString("status")),
                rs.getString("branch_name"), rs.getString("till_name"),
                rs.getString("cashier_name"), instant(rs.getTimestamp("opened_at")),
                instant(rs.getTimestamp("closed_at")),
                seesTakings || PosSessionStatus.RECONCILED.name().equals(rs.getString("status"))
                        ? rs.getBigDecimal("sales") : null,
                rs.getLong("sales_count")), pageParams.toArray());

        return new PageImpl<>(rows, PageRequest.of(pageNo, pageSize), total == null ? 0 : total);
    }

    /**
     * Table orders at {@code branchId} still open — not paid, not cancelled — at {@code asAt}: the
     * session's close, or now while it is open. Each order's state is its state at that moment.
     */
    public SessionReportDto.OpenBills openBills(Long companyId, Long branchId, Instant asAt) {
        Timestamp at = Timestamp.from(asAt);
        List<SessionReportDto.OpenBill> bills = jdbc.query("""
                SELECT o.order_number, tb.name AS table_name,
                       COALESCE(sv.display_name, op.display_name) AS waiter,
                       o.opened_at,
                       CASE WHEN o.billed_at IS NOT NULL AND o.billed_at <= ? THEN 'BILLED'
                            ELSE 'OPEN' END AS state,
                       CASE WHEN o.billed_at IS NOT NULL AND o.billed_at <= ?
                            THEN o.billed_total_amount END AS billed
                FROM restaurant_orders o
                LEFT JOIN restaurant_tables tb ON tb.id = o.restaurant_table_id
                LEFT JOIN app_users sv ON sv.id = o.served_by
                LEFT JOIN app_users op ON op.id = o.opened_by
                WHERE o.company_id = ? AND o.branch_id = ?
                  AND o.opened_at <= ?
                  AND (o.paid_at IS NULL OR o.paid_at > ?)
                  AND (o.cancelled_at IS NULL OR o.cancelled_at > ?)
                ORDER BY o.opened_at, o.id
                """, (rs, i) -> new SessionReportDto.OpenBill(rs.getString("order_number"),
                rs.getString("table_name"), rs.getString("waiter"),
                instant(rs.getTimestamp("opened_at")), rs.getString("state"),
                rs.getBigDecimal("billed")), at, at, companyId, branchId, at, at, at);
        BigDecimal billed = bills.stream().map(SessionReportDto.OpenBill::billedAmount)
                .filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new SessionReportDto.OpenBills(asAt.toString(), bills.size(), billed, bills);
    }

    private static String instant(Timestamp t) {
        return t == null ? null : t.toInstant().toString();
    }
}
