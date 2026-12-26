package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.BatchReportRowDto;
import com.erp.modules.stock.domain.dto.BatchReportSummaryDto;
import com.erp.modules.stock.domain.dto.LotTraceDto;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.BranchReadScope;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Batches in stock, and the story of one lot (ADR-0083). The caller's company, narrowed to the
 * branches they may read; other modules' tables are read by company-scoped SQL.
 */
@Component
public class BatchReportQuery {

    /** A batch is near expiry inside the product's window, else the company's. */
    private static final String BATCHES = """
            SELECT sb.uid, sb.lot_number, sb.manufacture_date, sb.expiry_date, sb.qty_on_hand,
                   p.uid AS product_uid, p.code AS product_code, p.name AS product_name,
                   u.name AS unit_name, b.name AS branch_name, l.name AS location_name,
                   h.avg_cost,
                   CASE WHEN sb.expiry_date < CAST(? AS date) THEN 'EXPIRED'
                        WHEN sb.expiry_date <= CAST(? AS date)
                             + COALESCE(p.near_expiry_days, s.near_expiry_days, 90) THEN 'NEAR'
                        ELSE 'OK' END AS status
              FROM stock_batches sb
              JOIN products p ON p.id = sb.product_id
              JOIN branches b ON b.id = sb.branch_id
              JOIN stock_locations l ON l.id = sb.location_id
              LEFT JOIN units_of_measure u ON u.id = p.base_unit_id
              LEFT JOIN sales_settings s ON s.company_id = sb.company_id
              LEFT JOIN stock_on_hand h ON h.company_id = sb.company_id
                    AND h.branch_id = sb.branch_id AND h.location_id = sb.location_id
                    AND h.product_id = sb.product_id
             WHERE sb.company_id = ? AND sb.qty_on_hand > 0
            """;

    private static final String TRACE = """
            SELECT COALESCE(m.occurred_at, e.created_at) AS occurred_at,
                   COALESCE(m.movement_type, 'ASSIGN') AS type,
                   m.source_document_type, m.source_document_uid,
                   COALESCE(i.invoice_number, d.delivery_number, sr.return_number, pr.return_no,
                            g.receipt_number, ret.return_number, t.transfer_number, c.count_number,
                            wo.wo_number, w.write_off_number) AS document_number,
                   COALESCE(i.buyer_name, ci.display_name, cd.display_name, cr.display_name,
                            cp.display_name, sg.display_name, sp.display_name) AS party_name,
                   COALESCE(ci.phone, cd.phone, cr.phone, cp.phone, sg.phone, sp.phone)
                            AS party_phone,
                   b.name AS branch_name, l.name AS location_name, e.quantity
              FROM stock_batch_entries e
              JOIN stock_batches sb ON sb.id = e.stock_batch_id
              JOIN branches b ON b.id = sb.branch_id
              JOIN stock_locations l ON l.id = sb.location_id
              LEFT JOIN stock_movements m ON m.id = e.stock_movement_id
              LEFT JOIN sales_invoices i ON m.source_document_type = 'SALES_INVOICE'
                    AND i.uid = m.source_document_uid AND i.company_id = e.company_id
              LEFT JOIN customers ci ON ci.id = i.customer_id
              LEFT JOIN deliveries d ON m.source_document_type = 'DELIVERY'
                    AND d.uid = m.source_document_uid AND d.company_id = e.company_id
              LEFT JOIN customers cd ON cd.id = d.customer_id
              LEFT JOIN sales_returns sr ON m.source_document_type = 'SALES_RETURN'
                    AND sr.uid = m.source_document_uid AND sr.company_id = e.company_id
              LEFT JOIN customers cr ON cr.id = sr.customer_id
              LEFT JOIN pos_sale_returns pr ON m.source_document_type = 'POS_SALE_RETURN'
                    AND pr.uid = m.source_document_uid AND pr.company_id = e.company_id
              LEFT JOIN sales_invoices pri ON pri.id = pr.sales_invoice_id
              LEFT JOIN customers cp ON cp.id = pri.customer_id
              LEFT JOIN goods_receipts g ON m.source_document_type = 'GOODS_RECEIPT'
                    AND g.uid = m.source_document_uid AND g.company_id = e.company_id
              LEFT JOIN suppliers sg ON sg.id = g.supplier_id
              LEFT JOIN purchase_returns ret ON m.source_document_type = 'PURCHASE_RETURN'
                    AND ret.uid = m.source_document_uid AND ret.company_id = e.company_id
              LEFT JOIN suppliers sp ON sp.id = ret.supplier_id
              LEFT JOIN stock_transfers t ON m.source_document_type = 'STOCK_TRANSFER'
                    AND t.uid = m.source_document_uid AND t.company_id = e.company_id
              LEFT JOIN stock_counts c ON m.source_document_type = 'STOCK_COUNT'
                    AND c.uid = m.source_document_uid AND c.company_id = e.company_id
              LEFT JOIN work_orders wo ON m.source_document_type = 'WORK_ORDER'
                    AND wo.uid = m.source_document_uid AND wo.company_id = e.company_id
              LEFT JOIN stock_write_offs w ON m.source_document_type = 'STOCK_WRITE_OFF'
                    AND w.uid = m.source_document_uid AND w.company_id = e.company_id
             WHERE e.company_id = ? AND sb.product_id = ? AND sb.lot_number = ?
            """;

    private final JdbcTemplate jdbc;
    private final PermissionResolver permissions;
    private final ScopeGuard scopeGuard;
    private final BranchReadGuard branchGuard;
    private final CompanyCalendar calendar;

    public BatchReportQuery(JdbcTemplate jdbc, PermissionResolver permissions,
                            ScopeGuard scopeGuard, BranchReadGuard branchGuard,
                            CompanyCalendar calendar) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.scopeGuard = scopeGuard;
        this.branchGuard = branchGuard;
        this.calendar = calendar;
    }

    /** @param status ALL, NEAR or EXPIRED; earliest expiry first */
    @Transactional(readOnly = true)
    public Page<BatchReportRowDto> report(String branchUid, String productUid, String status,
                                          Pageable pageable) {
        Long companyId = companyId();
        LocalDate today = calendar.today(companyId);
        List<Object> args = new ArrayList<>();
        String rows = filtered(companyId, today, branchUid, productUid, args);
        String wanted = switch (status == null ? "ALL" : status.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "ALL", "" -> "";
            case "NEAR" -> " WHERE r.status = 'NEAR'";
            case "EXPIRED" -> " WHERE r.status = 'EXPIRED'";
            default -> throw new IllegalArgumentException("Choose all, near expiry or expired.");
        };
        String from = " FROM (" + rows + ") r" + wanted;
        Long total = jdbc.queryForObject("SELECT count(*)" + from, Long.class, args.toArray());
        args.add(pageable.getPageSize());
        args.add(pageable.getOffset());
        boolean showCost = showCost();
        List<BatchReportRowDto> page = jdbc.query("SELECT r.*" + from
                        + " ORDER BY r.expiry_date ASC NULLS LAST, r.product_name, r.lot_number,"
                        + " r.uid LIMIT ? OFFSET ?",
                (rs, n) -> row(rs, today, showCost), args.toArray());
        return new PageImpl<>(page, pageable, total == null ? 0 : total);
    }

    @Transactional(readOnly = true)
    public BatchReportSummaryDto summary(String branchUid, String productUid) {
        Long companyId = companyId();
        List<Object> args = new ArrayList<>();
        String rows = filtered(companyId, calendar.today(companyId), branchUid, productUid, args);
        boolean showCost = showCost();
        return jdbc.queryForObject("""
                SELECT count(*) FILTER (WHERE r.status = 'NEAR') AS near_count,
                       round(COALESCE(sum(r.qty_on_hand * r.avg_cost)
                             FILTER (WHERE r.status = 'NEAR'), 0), 4) AS near_value,
                       count(*) FILTER (WHERE r.status = 'EXPIRED') AS expired_count,
                       round(COALESCE(sum(r.qty_on_hand * r.avg_cost)
                             FILTER (WHERE r.status = 'EXPIRED'), 0), 4) AS expired_value
                  FROM (""" + rows + ") r",
                (rs, n) -> new BatchReportSummaryDto(rs.getInt("near_count"),
                        showCost ? rs.getBigDecimal("near_value") : null,
                        rs.getInt("expired_count"),
                        showCost ? rs.getBigDecimal("expired_value") : null),
                args.toArray());
    }

    @Transactional(readOnly = true)
    public LotTraceDto trace(String productUid, String lotNumber) {
        Long companyId = companyId();
        String lot = lotNumber == null ? "" : lotNumber.trim();
        if (lot.isEmpty()) {
            throw new IllegalArgumentException("Enter a batch number.");
        }
        BranchReadScope scope = branchGuard.readScope(RequestContext.get(), companyId, null);
        long productId = productId(companyId, productUid);
        LotTraceDto.Product product = jdbc.queryForObject("""
                SELECT p.uid, p.code, p.name, u.name AS unit_name FROM products p
                  LEFT JOIN units_of_measure u ON u.id = p.base_unit_id
                 WHERE p.company_id = ? AND p.id = ?
                """, (rs, n) -> new LotTraceDto.Product(rs.getString("uid"), rs.getString("code"),
                rs.getString("name"), rs.getString("unit_name")), companyId, productId);

        List<Held> held = jdbc.query("""
                SELECT count(*) AS batches, sum(sb.qty_on_hand) AS qty, min(sb.expiry_date) AS expiry
                  FROM stock_batches sb
                 WHERE sb.company_id = ? AND sb.product_id = ? AND sb.lot_number = ?
                """ + scope.sql("sb.branch_id"),
                (rs, n) -> {
                    Date expiry = rs.getDate("expiry");
                    return new Held(rs.getInt("batches"), rs.getBigDecimal("qty"),
                            expiry == null ? null : expiry.toLocalDate());
                }, companyId, productId, lot);
        Held stock = held.get(0);
        if (stock.batches() == 0) {
            throw new NotFoundException("No batch with that number was found for this product.");
        }
        List<LotTraceDto.Movement> movements = jdbc.query(
                TRACE + scope.sql("sb.branch_id") + " ORDER BY occurred_at, e.id",
                (rs, n) -> new LotTraceDto.Movement(rs.getTimestamp("occurred_at").toInstant(),
                        rs.getString("type"), rs.getString("source_document_type"),
                        rs.getString("source_document_uid"), rs.getString("document_number"),
                        rs.getString("party_name"), rs.getString("party_phone"),
                        rs.getString("branch_name"), rs.getString("location_name"),
                        rs.getBigDecimal("quantity")),
                companyId, productId, lot);
        return new LotTraceDto(product, lot, stock.expiry(), stock.qty(),
                net(movements, "GOODS_RECEIPT", "GOODS_RECEIPT_REVERSAL"),
                net(movements, "SALE_ISSUE", "SALE_REVERSAL").negate(), movements);
    }

    private record Held(int batches, BigDecimal qty, LocalDate expiry) {
    }

    private static BigDecimal net(List<LotTraceDto.Movement> movements, String... types) {
        List<String> wanted = List.of(types);
        return movements.stream().filter(m -> wanted.contains(m.type()))
                .map(LotTraceDto.Movement::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String filtered(Long companyId, LocalDate today, String branchUid, String productUid,
                            List<Object> args) {
        Long branchId = null;
        if (branchUid != null && !branchUid.isBlank()) {
            branchId = one("SELECT id FROM branches WHERE company_id = ? AND uid = ?",
                    companyId, branchUid.trim(), "That branch was not found.");
        }
        BranchReadScope scope = branchGuard.readScope(RequestContext.get(), companyId, branchId);
        args.add(Date.valueOf(today));
        args.add(Date.valueOf(today));
        args.add(companyId);
        String sql = BATCHES + scope.sql("sb.branch_id");
        if (productUid != null && !productUid.isBlank()) {
            sql += " AND sb.product_id = ?";
            args.add(productId(companyId, productUid));
        }
        return sql;
    }

    private long productId(Long companyId, String uid) {
        return one("SELECT id FROM products WHERE company_id = ? AND uid = ?", companyId, uid,
                "That product was not found.");
    }

    private Long one(String sql, Long companyId, String uid, String missing) {
        return jdbc.queryForList(sql, Long.class, companyId, uid).stream().findFirst()
                .orElseThrow(() -> new NotFoundException(missing));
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
        return permissions.hasPermission(RequestContext.get(),
                StockWriteOffReadQuery.COST_PERMISSION, System.currentTimeMillis());
    }

    private static BatchReportRowDto row(ResultSet rs, LocalDate today, boolean showCost)
            throws SQLException {
        Date made = rs.getDate("manufacture_date");
        Date expires = rs.getDate("expiry_date");
        LocalDate expiry = expires == null ? null : expires.toLocalDate();
        BigDecimal qty = rs.getBigDecimal("qty_on_hand");
        BigDecimal cost = showCost ? rs.getBigDecimal("avg_cost") : null;
        return new BatchReportRowDto(rs.getString("uid"), rs.getString("product_uid"),
                rs.getString("product_code"), rs.getString("product_name"),
                rs.getString("branch_name"), rs.getString("location_name"),
                rs.getString("lot_number"), made == null ? null : made.toLocalDate(), expiry,
                expiry == null ? null : (int) ChronoUnit.DAYS.between(today, expiry), qty,
                rs.getString("unit_name"), cost,
                cost == null ? null
                        : qty.multiply(cost).setScale(4, java.math.RoundingMode.HALF_UP),
                rs.getString("status"));
    }
}
