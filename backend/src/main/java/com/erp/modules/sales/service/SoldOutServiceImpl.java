package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.sales.domain.dto.SetSoldOutRequest;
import com.erp.modules.sales.domain.dto.SoldOutDto;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.Ulid;
import com.erp.platform.common.time.CompanyCalendar;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@inheritDoc}
 *
 * <p>Used since the mark = order lines added after it and not void, plus till sales made after it
 * that did not come from an order. A sale made offline before the mark but synced later carries the
 * time it was sold, so it is not counted.
 */
@Service
@Transactional
public class SoldOutServiceImpl implements SoldOutService {

    /** What was used of product {@code m.product_id} since {@code m.counted_from}, in base units. */
    private static final String USED = """
            (COALESCE((SELECT SUM(l.quantity * COALESCE(k.factor_to_base, 1))
                       FROM restaurant_order_lines l
                       JOIN restaurant_orders o ON o.id = l.restaurant_order_id
                       LEFT JOIN product_bulk_packs k
                              ON k.product_id = l.product_id AND k.unit_id = l.unit_id
                       WHERE l.company_id = m.company_id AND l.branch_id = m.branch_id
                         AND l.product_id = m.product_id AND l.created_at > m.counted_from
                         AND l.status <> 'VOIDED' AND o.status <> 'CANCELLED'), 0)
             + COALESCE((SELECT SUM(l.qty_in_base)
                         FROM sales_invoices i
                         JOIN sales_invoice_lines l ON l.invoice_id = i.id
                         WHERE i.company_id = m.company_id AND i.branch_id = m.branch_id
                           AND i.origin = 'POS' AND i.status = 'FINALISED'
                           AND i.finalised_at > m.counted_from AND l.product_id = m.product_id
                           AND NOT EXISTS (SELECT 1 FROM restaurant_orders o
                                           WHERE o.sales_invoice_id = i.id)), 0))
            """;

    private record Mark(Long id, Long productId, String productName, BigDecimal limit,
                        Instant countedFrom) {}

    private record Item(Long id, String uid, String name) {}

    private final JdbcTemplate jdbc;
    private final RestaurantScope scope;
    private final CompanyCalendar calendar;
    private final AuditService audit;

    SoldOutServiceImpl(JdbcTemplate jdbc, RestaurantScope scope, CompanyCalendar calendar,
                       AuditService audit) {
        this.jdbc = jdbc;
        this.scope = scope;
        this.calendar = calendar;
        this.audit = audit;
    }

    // ---- the list -------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<SoldOutDto> list(String branchUid) {
        return read(scope.companyId(), scope.branchId(branchUid), null);
    }

    /** @param productId one item, or null for all */
    private List<SoldOutDto> read(Long companyId, Long branchId, Long productId) {
        return jdbc.query("SELECT m.*, p.uid AS product_uid, p.name AS product_name,"
                        + " u.display_name AS marker, " + USED + " AS used"
                        + " FROM product_sold_out m"
                        + " JOIN products p ON p.id = m.product_id"
                        + " LEFT JOIN app_users u ON u.id = COALESCE(m.updated_by, m.created_by)"
                        + " WHERE m.company_id = ? AND m.branch_id = ? AND m.business_date = ?"
                        + " AND m.product_id = COALESCE(?::bigint, m.product_id)"
                        + " ORDER BY p.name, p.id",
                (rs, n) -> new SoldOutDto(rs.getString("uid"), rs.getString("product_uid"),
                        rs.getLong("product_id"), rs.getString("product_name"),
                        rs.getBigDecimal("limit_qty").stripTrailingZeros(),
                        rs.getBigDecimal("limit_qty").subtract(rs.getBigDecimal("used"))
                                .max(BigDecimal.ZERO).stripTrailingZeros(),
                        rs.getString("marker"), rs.getTimestamp("counted_from").toInstant()),
                companyId, branchId, calendar.today(companyId), productId);
    }

    @Override
    public SoldOutDto set(SetSoldOutRequest req) {
        Long companyId = scope.companyId();
        Long branchId = scope.branchId(req.branchUid());
        Item item = item(companyId, req.productUid());
        Long actor = scope.actorId();
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("""
                INSERT INTO product_sold_out (uid, company_id, branch_id, product_id, business_date,
                    limit_qty, counted_from, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (branch_id, product_id) DO UPDATE
                SET business_date = EXCLUDED.business_date, limit_qty = EXCLUDED.limit_qty,
                    counted_from = EXCLUDED.counted_from, updated_at = now(),
                    updated_by = EXCLUDED.created_by, version = product_sold_out.version + 1
                """, Ulid.next(), companyId, branchId, item.id(), calendar.today(companyId),
                req.limitQty(), now, actor);
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_SOLD_OUT_SET, "products", item.id(),
                item.uid()).detail(Map.of(
                        "branchId", String.valueOf(branchId),
                        "limitQty", req.limitQty().toPlainString())));
        return read(companyId, branchId, item.id()).get(0);
    }

    @Override
    public void clear(String branchUid, String productUid) {
        Long companyId = scope.companyId();
        Long branchId = scope.branchId(branchUid);
        Item item = item(companyId, productUid);
        if (jdbc.update("DELETE FROM product_sold_out"
                + " WHERE company_id = ? AND branch_id = ? AND product_id = ?", companyId, branchId,
                item.id()) == 1) {
            audit.record(AuditEvent.of(AuditActions.RESTAURANT_SOLD_OUT_CLEAR, "products",
                    item.id(), item.uid()).detail(Map.of("branchId", String.valueOf(branchId))));
        }
    }

    private Item item(Long companyId, String productUid) {
        return jdbc.query("SELECT id, uid, name FROM products WHERE company_id = ? AND uid = ?",
                        (rs, n) -> new Item(rs.getLong(1), rs.getString(2), rs.getString(3)),
                        companyId, productUid).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("This menu item was not found."));
    }

    // ---- the check --------------------------------------------------------------------

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void assertAvailable(Long companyId, Long branchId, List<Wanted> wanted) {
        check(companyId, branchId, wanted, null);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void assertRaise(Long companyId, Long branchId, List<Wanted> raise, Instant lineAddedAt) {
        check(companyId, branchId, raise, lineAddedAt);
    }

    private void check(Long companyId, Long branchId, List<Wanted> wanted, Instant lineAddedAt) {
        if (wanted.isEmpty()) {
            return;
        }
        LocalDate today = calendar.today(companyId);
        // Locked in one order everywhere, so two sales of the same items wait and never deadlock.
        List<Mark> marks = jdbc.query("""
                SELECT m.id, m.product_id, p.name, m.limit_qty, m.counted_from
                FROM product_sold_out m
                JOIN products p ON p.id = m.product_id
                WHERE m.company_id = ? AND m.branch_id = ? AND m.business_date = ?
                  AND m.product_id = ANY (?)
                ORDER BY m.product_id
                FOR UPDATE OF m
                """,
                (rs, n) -> new Mark(rs.getLong(1), rs.getLong(2), rs.getString(3),
                        rs.getBigDecimal(4), rs.getTimestamp(5).toInstant()),
                companyId, branchId, today,
                wanted.stream().map(Wanted::productId).distinct().toArray(Long[]::new));
        for (Mark mark : marks) {
            // The same item may be on several lines.
            BigDecimal asked = wanted.stream().filter(x -> x.productId().equals(mark.productId()))
                    .map(this::inBase).reduce(BigDecimal.ZERO, BigDecimal::add);
            // Read after the lock, so it includes what the till we waited for just took.
            BigDecimal left = mark.limit().signum() == 0 ? BigDecimal.ZERO
                    : mark.limit().subtract(jdbc.queryForObject(
                            "SELECT " + USED + " FROM product_sold_out m WHERE m.id = ?",
                            BigDecimal.class, mark.id()));
            if (left.signum() <= 0) {
                throw PosSaleFlowException.rejected(mark.productName() + " is sold out today.",
                        SOLD_OUT);
            }
            if (asked.compareTo(left) > 0) {
                throw PosSaleFlowException.rejected("Only " + left.stripTrailingZeros().toPlainString()
                        + " left of " + mark.productName() + ".", ONLY_N_LEFT);
            }
            if (lineAddedAt != null && !lineAddedAt.isAfter(mark.countedFrom())) {
                jdbc.update("UPDATE product_sold_out SET limit_qty = limit_qty - ?,"
                        + " version = version + 1 WHERE company_id = ? AND id = ?", asked, companyId,
                        mark.id());
            }
        }
    }

    private BigDecimal inBase(Wanted w) {
        if (w.unitId() == null) {
            return w.quantity();
        }
        return jdbc.queryForList("SELECT factor_to_base FROM product_bulk_packs"
                        + " WHERE product_id = ? AND unit_id = ?", BigDecimal.class, w.productId(),
                        w.unitId()).stream().findFirst().map(w.quantity()::multiply)
                .orElse(w.quantity());
    }
}
