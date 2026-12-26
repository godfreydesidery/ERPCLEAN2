package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.KitchenBatchDto;
import com.erp.modules.stock.domain.entity.KitchenBatch;
import com.erp.modules.stock.domain.enums.KitchenBatchStatus;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reads kitchen batches with the names they point at (ADR-0085 B-4), scoped to company and branch. */
@Component
public class KitchenBatchReadQuery {

    private static final String HEADER = """
            SELECT k.id, k.uid, k.batch_number, b.uid AS branch_uid, b.name AS branch_name,
                   l.uid AS location_uid, l.name AS location_name, p.uid AS product_uid,
                   p.name AS product_name, u.name AS unit_name, k.quantity, k.unit_cost_amount,
                   k.total_cost_amount, k.lot_number, k.expiry_date, k.note, k.status, k.created_at,
                   cu.display_name AS created_by_name, k.reversed_at,
                   ru.display_name AS reversed_by_name, k.reverse_reason
              FROM kitchen_batches k
              JOIN branches b ON b.id = k.branch_id
              JOIN stock_locations l ON l.id = k.location_id
              JOIN products p ON p.id = k.product_id
              LEFT JOIN units_of_measure u ON u.id = p.base_unit_id
              LEFT JOIN app_users cu ON cu.id = k.created_by
              LEFT JOIN app_users ru ON ru.id = k.reversed_by
             WHERE k.company_id = ?
            """;

    private static final String LINES = """
            SELECT p.uid AS product_uid, p.name AS product_name, u.name AS unit_name,
                   x.planned_quantity, x.quantity, x.unit_cost_amount, x.value_amount
              FROM kitchen_batch_lines x
              JOIN kitchen_batches k ON k.id = x.kitchen_batch_id
              JOIN products p ON p.id = x.product_id
              LEFT JOIN units_of_measure u ON u.id = p.base_unit_id
             WHERE k.company_id = ? AND k.id = ?
             ORDER BY x.line_no
            """;

    private final JdbcTemplate jdbc;
    private final PermissionResolver permissions;
    private final ScopeGuard scopeGuard;
    private final BranchReadGuard branchGuard;
    private final CompanyCalendar calendar;

    public KitchenBatchReadQuery(JdbcTemplate jdbc, PermissionResolver permissions,
                                 ScopeGuard scopeGuard, BranchReadGuard branchGuard,
                                 CompanyCalendar calendar) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.scopeGuard = scopeGuard;
        this.branchGuard = branchGuard;
        this.calendar = calendar;
    }

    @Transactional(readOnly = true)
    public KitchenBatchDto getByUid(String uid) {
        Long companyId = companyId();
        String scope = branchGuard.readScope(RequestContext.get(), companyId, null)
                .sql("k.branch_id");
        boolean showCost = showCost();
        return jdbc.query(HEADER + " AND k.uid = ?" + scope,
                        (rs, n) -> row(rs, companyId, showCost, true), companyId, uid)
                .stream().findFirst()
                .orElseThrow(() -> new NotFoundException("That batch was not found."));
    }

    /** For a caller that has just written the batch and already checked access to it. */
    KitchenBatchDto get(Long companyId, Long id) {
        boolean showCost = showCost();
        return jdbc.queryForObject(HEADER + " AND k.id = ?",
                (rs, n) -> row(rs, companyId, showCost, true), companyId, id);
    }

    /** Newest first; dates are the day the batch was made. */
    @Transactional(readOnly = true)
    public Page<KitchenBatchDto> list(String branchUid, LocalDate from, LocalDate to,
                                      Pageable pageable) {
        Long companyId = companyId();
        StringBuilder where = new StringBuilder(branchGuard.readScope(RequestContext.get(),
                companyId, branchId(companyId, branchUid)).sql("k.branch_id"));
        List<Object> args = new ArrayList<>(List.of(companyId));
        if (from != null) {
            where.append(" AND k.created_at >= ?");
            args.add(Timestamp.from(from.atStartOfDay(calendar.zoneOf(companyId)).toInstant()));
        }
        if (to != null) {
            where.append(" AND k.created_at < ?");
            args.add(Timestamp.from(
                    to.plusDays(1).atStartOfDay(calendar.zoneOf(companyId)).toInstant()));
        }
        Long total = jdbc.queryForObject(
                "SELECT count(*) FROM kitchen_batches k WHERE k.company_id = ?" + where,
                Long.class, args.toArray());
        args.add(pageable.getPageSize());
        args.add(pageable.getOffset());
        boolean showCost = showCost();
        List<KitchenBatchDto> rows = jdbc.query(
                HEADER + where + " ORDER BY k.created_at DESC, k.id DESC LIMIT ? OFFSET ?",
                (rs, n) -> row(rs, companyId, showCost, false), args.toArray());
        return new PageImpl<>(rows, pageable, total == null ? 0 : total);
    }

    /** One batch at a time per company, to the end of the transaction. */
    void lockBatches(Long companyId) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended('KITCHEN_BATCH:' || ?, 0))",
                rs -> { }, String.valueOf(companyId));
    }

    /** What else came in at the batch's location after it, net of what was sent back or reversed. */
    BigDecimal receivedSince(KitchenBatch batch) {
        BigDecimal in = jdbc.queryForObject("""
                SELECT COALESCE(sum(m.quantity), 0)
                  FROM stock_movements m
                 WHERE m.company_id = ? AND m.branch_id = ? AND m.location_id = ? AND m.product_id = ?
                   AND m.id > (SELECT x.id FROM stock_movements x WHERE x.uid = ?)
                   AND (m.movement_type IN ('GOODS_RECEIPT', 'GOODS_RECEIPT_REVERSAL',
                                            'PRODUCTION_RECEIPT', 'TRANSFER_IN',
                                            'OPENING_BALANCE')
                        OR (m.movement_type = 'ADJUSTMENT' AND m.quantity > 0))
                """, BigDecimal.class, batch.getCompanyId(), batch.getBranchId(),
                batch.getLocationId(), batch.getProductId(), batch.getMovementUid());
        return in == null ? BigDecimal.ZERO : in.max(BigDecimal.ZERO);
    }

    private Long branchId(Long companyId, String branchUid) {
        if (branchUid == null || branchUid.isBlank()) {
            return null;
        }
        return jdbc.queryForList("SELECT id FROM branches WHERE company_id = ? AND uid = ?",
                        Long.class, companyId, branchUid.trim()).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("That branch was not found."));
    }

    private Long companyId() {
        RequestContext.Principal caller = RequestContext.get();
        if (caller == null || caller.companyId() == null) {
            throw new ForbiddenException("Select a company first.");
        }
        scopeGuard.assertCanActIn(caller, caller.companyId());
        return caller.companyId();
    }

    private boolean showCost() {
        return permissions.hasPermission(RequestContext.get(), StockWriteOffReadQuery.COST_PERMISSION,
                System.currentTimeMillis());
    }

    private KitchenBatchDto row(ResultSet rs, Long companyId, boolean showCost, boolean withLines)
            throws SQLException {
        List<KitchenBatchDto.Line> lines = !withLines ? List.of() : jdbc.query(LINES,
                (l, n) -> new KitchenBatchDto.Line(l.getString("product_uid"),
                        l.getString("product_name"), l.getString("unit_name"),
                        l.getBigDecimal("planned_quantity"), l.getBigDecimal("quantity"),
                        showCost ? l.getBigDecimal("unit_cost_amount") : null,
                        showCost ? l.getBigDecimal("value_amount") : null),
                companyId, rs.getLong("id"));
        Date expiry = rs.getDate("expiry_date");
        return new KitchenBatchDto(rs.getString("uid"), rs.getString("batch_number"),
                rs.getString("branch_uid"), rs.getString("branch_name"),
                rs.getString("location_uid"), rs.getString("location_name"),
                rs.getString("product_uid"), rs.getString("product_name"),
                rs.getString("unit_name"), rs.getBigDecimal("quantity"),
                showCost ? rs.getBigDecimal("unit_cost_amount") : null,
                showCost ? rs.getBigDecimal("total_cost_amount") : null,
                rs.getString("lot_number"), expiry == null ? null : expiry.toLocalDate(),
                rs.getString("note"), KitchenBatchStatus.valueOf(rs.getString("status")),
                instant(rs.getTimestamp("created_at")), rs.getString("created_by_name"),
                instant(rs.getTimestamp("reversed_at")), rs.getString("reversed_by_name"),
                rs.getString("reverse_reason"), lines);
    }

    private static Instant instant(Timestamp at) {
        return at == null ? null : at.toInstant();
    }
}
