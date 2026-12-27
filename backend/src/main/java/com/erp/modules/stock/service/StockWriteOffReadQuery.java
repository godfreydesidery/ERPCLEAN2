package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.StockWriteOffDto;
import com.erp.modules.stock.domain.dto.StockWriteOffLineDto;
import com.erp.modules.stock.domain.dto.WriteOffSummaryRowDto;
import com.erp.modules.stock.domain.enums.ClaimStatus;
import com.erp.modules.stock.domain.enums.WriteOffReason;
import com.erp.modules.stock.domain.enums.WriteOffStatus;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.BranchReadScope;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads write-offs for the screens: the caller's company, narrowed to the branches they may read.
 * Names from other modules come by company-scoped SQL.
 */
@Component
public class StockWriteOffReadQuery {

    static final String COST_PERMISSION = "INVENTORY.VALUATION.VIEW";

    private static final String HEADER = """
            SELECT w.id, w.uid, w.write_off_number, w.status, w.reason_code, w.note,
                   w.branch_id, b.name AS branch_name, l.uid AS location_uid,
                   l.name AS location_name, w.created_at, cu.display_name AS created_by_name,
                   su.display_name AS submitted_by_name, w.submitted_by, du.display_name AS decided_by_name,
                   w.decided_at, w.decision_note, s.uid AS supplier_uid,
                   s.display_name AS supplier_name, w.claim_status, w.claim_reference
              FROM stock_write_offs w
              JOIN branches b ON b.id = w.branch_id
              JOIN stock_locations l ON l.id = w.location_id
              LEFT JOIN app_users cu ON cu.id = w.created_by
              LEFT JOIN app_users su ON su.id = w.submitted_by
              LEFT JOIN app_users du ON du.id = w.decided_by
              LEFT JOIN suppliers s ON s.id = w.claim_supplier_id AND s.company_id = w.company_id
             WHERE w.company_id = ?
            """;

    /** Until it is posted a line shows today's average cost, so the approver sees what it is worth. */
    private static final String LINES = """
            SELECT x.uid, p.uid AS product_uid, x.product_code, x.product_name,
                   u.name AS unit_name, sb.uid AS batch_uid, sb.lot_number, sb.expiry_date,
                   x.qty_in_base,
                   CASE WHEN w.status IN ('DRAFT', 'SUBMITTED') THEN h.avg_cost
                        ELSE x.unit_cost_amount END AS unit_cost_amount,
                   CASE WHEN w.status IN ('DRAFT', 'SUBMITTED') THEN round(h.avg_cost * x.qty_in_base, 4)
                        ELSE x.value_amount END AS value_amount
              FROM stock_write_off_lines x
              JOIN stock_write_offs w ON w.id = x.stock_write_off_id
              JOIN products p ON p.id = x.product_id
              LEFT JOIN units_of_measure u ON u.id = p.base_unit_id
              LEFT JOIN stock_batches sb ON sb.id = x.stock_batch_id
              LEFT JOIN stock_on_hand h ON h.company_id = w.company_id AND h.branch_id = w.branch_id
                    AND h.location_id = w.location_id AND h.product_id = x.product_id
             WHERE w.company_id = ? AND w.id = ?
             ORDER BY x.line_no
            """;

    private final JdbcTemplate jdbc;
    private final PermissionResolver permissions;
    private final ScopeGuard scopeGuard;
    private final BranchReadGuard branchGuard;
    private final CompanyCalendar calendar;

    public StockWriteOffReadQuery(JdbcTemplate jdbc, PermissionResolver permissions,
                                  ScopeGuard scopeGuard, BranchReadGuard branchGuard,
                                  CompanyCalendar calendar) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.scopeGuard = scopeGuard;
        this.branchGuard = branchGuard;
        this.calendar = calendar;
    }

    @Transactional(readOnly = true)
    public StockWriteOffDto getByUid(String uid) {
        Long companyId = companyId();
        BranchReadScope scope = scope(companyId);
        boolean showCost = showCost();
        List<Object> args = new ArrayList<>(List.of(companyId, uid));
        return jdbc.query(HEADER + " AND w.uid = ?" + scope.sql("w.branch_id") + onlyOwn(args, false),
                        (rs, n) -> header(rs, companyId, showCost), args.toArray())
                .stream().findFirst()
                .orElseThrow(() -> new NotFoundException("That write-off was not found."));
    }

    /**
     * A caller who may record write-offs but not see them all, such as a cook, sees only the ones
     * they created (ADR-0085 B-1). Anyone may ask for just those with {@code mine}.
     */
    private String onlyOwn(List<Object> args, boolean mine) {
        RequestContext.Principal caller = RequestContext.get();
        if (!mine && permissions.hasPermission(caller, "INVENTORY.EXPIRY.VIEW",
                System.currentTimeMillis())) {
            return "";
        }
        args.add(caller.userId());
        return " AND w.created_by = ?";
    }

    /** For a caller that has just written the document and already checked access to it. */
    StockWriteOffDto get(Long companyId, Long id) {
        boolean showCost = showCost();
        return jdbc.queryForObject(HEADER + " AND w.id = ?",
                (rs, n) -> header(rs, companyId, showCost), companyId, id);
    }

    /** Newest first; dates are the day the write-off was created. */
    @Transactional(readOnly = true)
    public Page<StockWriteOffDto> list(WriteOffStatus status, WriteOffReason reason,
                                       LocalDate from, LocalDate to, boolean mine,
                                       Pageable pageable) {
        Long companyId = companyId();
        StringBuilder where = new StringBuilder(scope(companyId).sql("w.branch_id"));
        List<Object> args = new ArrayList<>(List.of(companyId));
        where.append(onlyOwn(args, mine));
        if (status != null) {
            where.append(" AND w.status = ?");
            args.add(status.name());
        }
        if (reason != null) {
            where.append(" AND w.reason_code = ?");
            args.add(reason.name());
        }
        between(where, args, "w.created_at", companyId, from, to);
        Long total = jdbc.queryForObject(
                "SELECT count(*) FROM stock_write_offs w WHERE w.company_id = ?" + where,
                Long.class, args.toArray());
        args.add(pageable.getPageSize());
        args.add(pageable.getOffset());
        boolean showCost = showCost();
        List<StockWriteOffDto> rows = jdbc.query(
                HEADER + where + " ORDER BY w.created_at DESC, w.id DESC LIMIT ? OFFSET ?",
                (rs, n) -> header(rs, companyId, showCost), args.toArray());
        return new PageImpl<>(rows, pageable, total == null ? 0 : total);
    }

    /** Posted write-offs by reason; dates are the day of posting. */
    @Transactional(readOnly = true)
    public List<WriteOffSummaryRowDto> summary(LocalDate from, LocalDate to) {
        Long companyId = companyId();
        StringBuilder where = new StringBuilder(scope(companyId).sql("w.branch_id"));
        List<Object> args = new ArrayList<>(List.of(companyId));
        between(where, args, "w.decided_at", companyId, from, to);
        boolean showCost = showCost();
        return jdbc.query("""
                SELECT w.reason_code, count(DISTINCT w.id) AS documents,
                       sum(x.qty_in_base) AS quantity, COALESCE(sum(x.value_amount), 0) AS value
                  FROM stock_write_offs w
                  JOIN stock_write_off_lines x ON x.stock_write_off_id = w.id
                 WHERE w.company_id = ? AND w.status = 'POSTED'
                """ + where + " GROUP BY w.reason_code ORDER BY w.reason_code",
                (rs, n) -> new WriteOffSummaryRowDto(
                        WriteOffReason.valueOf(rs.getString("reason_code")),
                        rs.getInt("documents"), rs.getBigDecimal("quantity"),
                        showCost ? rs.getBigDecimal("value") : null),
                args.toArray());
    }

    Long supplierId(Long companyId, String uid) {
        return jdbc.queryForList("SELECT id FROM suppliers WHERE company_id = ? AND uid = ?",
                Long.class, companyId, uid).stream().findFirst().orElse(null);
    }

    private void between(StringBuilder where, List<Object> args, String column, Long companyId,
                         LocalDate from, LocalDate to) {
        if (from != null) {
            where.append(" AND ").append(column).append(" >= ?");
            args.add(Timestamp.from(from.atStartOfDay(calendar.zoneOf(companyId)).toInstant()));
        }
        if (to != null) {
            where.append(" AND ").append(column).append(" < ?");
            args.add(Timestamp.from(
                    to.plusDays(1).atStartOfDay(calendar.zoneOf(companyId)).toInstant()));
        }
    }

    private Long companyId() {
        RequestContext.Principal caller = RequestContext.get();
        if (caller == null || caller.companyId() == null) {
            throw new ForbiddenException("Select a company first.");
        }
        scopeGuard.assertCanActIn(caller, caller.companyId());
        return caller.companyId();
    }

    private BranchReadScope scope(Long companyId) {
        return branchGuard.readScope(RequestContext.get(), companyId, null);
    }

    private boolean showCost() {
        return permissions.hasPermission(RequestContext.get(), COST_PERMISSION,
                System.currentTimeMillis());
    }

    private StockWriteOffDto header(ResultSet rs, Long companyId, boolean showCost)
            throws SQLException {
        List<StockWriteOffLineDto> lines =
                jdbc.query(LINES, (l, n) -> line(l, showCost), companyId, rs.getLong("id"));
        BigDecimal total = lines.stream().map(StockWriteOffLineDto::value).filter(Objects::nonNull)
                .reduce(BigDecimal::add).orElse(null);
        long submittedBy = rs.getLong("submitted_by");
        return new StockWriteOffDto(rs.getString("uid"), rs.getString("write_off_number"),
                WriteOffStatus.valueOf(rs.getString("status")),
                WriteOffReason.valueOf(rs.getString("reason_code")), rs.getString("note"),
                rs.getString("branch_name"), rs.getString("location_uid"),
                rs.getString("location_name"), instant(rs.getTimestamp("created_at")),
                rs.getString("created_by_name"), rs.getString("submitted_by_name"),
                submittedBy != 0 && Objects.equals(submittedBy, RequestContext.get().userId()),
                rs.getString("decided_by_name"), instant(rs.getTimestamp("decided_at")),
                rs.getString("decision_note"), rs.getString("supplier_uid"),
                rs.getString("supplier_name"), ClaimStatus.valueOf(rs.getString("claim_status")),
                rs.getString("claim_reference"),
                total, lines);
    }

    private static StockWriteOffLineDto line(ResultSet rs, boolean showCost) throws SQLException {
        java.sql.Date expiry = rs.getDate("expiry_date");
        BigDecimal cost = showCost ? rs.getBigDecimal("unit_cost_amount") : null;
        BigDecimal value = showCost ? rs.getBigDecimal("value_amount") : null;
        return new StockWriteOffLineDto(rs.getString("uid"), rs.getString("product_uid"),
                rs.getString("product_code"), rs.getString("product_name"),
                rs.getString("unit_name"), rs.getString("batch_uid"), rs.getString("lot_number"),
                expiry == null ? null : expiry.toLocalDate(), rs.getBigDecimal("qty_in_base"),
                cost, value);
    }

    private static Instant instant(Timestamp at) {
        return at == null ? null : at.toInstant();
    }
}
