package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.BranchStockDto;
import com.erp.modules.stock.domain.dto.BranchStockRowDto;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.BranchReadScope;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.util.List;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cross-branch stock of one item (G-51 / PSL-03): on hand, reserved, available and in transit for
 * each branch the caller may read, so a salesperson quoting in one branch can see whether another
 * branch could fill the order.
 *
 * <p><b>Scope.</b> The company is the caller's own (request context), and the product is resolved
 * by uid INSIDE that company, so another tenant's uid is simply "not found". The branches come from
 * {@link BranchReadGuard#readScope} with no branch filter — every branch for a company-wide caller,
 * only their assigned branches for a branch-limited one. No cost or value is read: this is a
 * quantity answer for people who may not see buying prices.
 *
 * <p>Scalar SQL, like the other stock read models; nothing crosses a module boundary.
 */
@Component
@Transactional(readOnly = true)
public class BranchStockQuery {

    private final JdbcTemplate    jdbc;
    private final ScopeGuard      scopeGuard;
    private final BranchReadGuard branchGuard;

    public BranchStockQuery(JdbcTemplate jdbc, ScopeGuard scopeGuard, BranchReadGuard branchGuard) {
        this.jdbc        = jdbc;
        this.scopeGuard  = scopeGuard;
        this.branchGuard = branchGuard;
    }

    /**
     * @param productUid the item; must belong to the caller's company
     */
    public BranchStockDto forProduct(String productUid) {
        RequestContext.Principal principal = RequestContext.get();
        Long companyId = principal.companyId();
        scopeGuard.assertCanActIn(principal, companyId);

        List<Product> found = jdbc.query(
                """
                SELECT p.id, p.uid, p.code, p.name, p.stockable, u.name AS unit_name
                FROM products p
                LEFT JOIN units_of_measure u ON u.id = p.base_unit_id
                WHERE p.uid = ? AND p.company_id = ?
                """,
                (rs, n) -> new Product(rs.getLong("id"), rs.getString("uid"), rs.getString("code"),
                        rs.getString("name"), rs.getBoolean("stockable"), rs.getString("unit_name")),
                productUid, companyId);
        if (found.isEmpty()) {
            throw new NotFoundException("Product not found.");
        }
        Product product = found.get(0);

        BranchReadScope scope = branchGuard.readScope(principal, companyId, null);
        Long activeBranchId = principal.branchId();

        // The in-transit location is excluded from on hand (its stock is reported as in transit,
        // from the dispatched transfers) — the same rule as the Reorder Report's velocity figures.
        String sql = """
                SELECT b.id, b.uid, b.code, b.name,
                       COALESCE(st.on_hand, 0)  AS on_hand,
                       COALESCE(st.reserved, 0) AS reserved,
                       COALESCE(tr.qty, 0)      AS in_transit
                FROM branches b
                LEFT JOIN (
                    SELECT s.branch_id,
                           SUM(s.quantity)     AS on_hand,
                           SUM(s.reserved_qty) AS reserved
                    FROM stock_on_hand s
                    JOIN stock_locations l ON l.id = s.location_id
                    WHERE s.company_id = ?
                      AND s.product_id = ?
                      AND NOT (l.code LIKE 'TRANSIT-%' AND NOT l.is_default)
                    GROUP BY s.branch_id
                ) st ON st.branch_id = b.id
                LEFT JOIN (
                    SELECT t.dest_branch_id AS branch_id, SUM(tl.qty_transferred_base) AS qty
                    FROM stock_transfer_lines tl
                    JOIN stock_transfers t ON t.id = tl.stock_transfer_id
                    WHERE t.company_id = ?
                      AND tl.product_id = ?
                      AND t.status = 'DISPATCHED'
                    GROUP BY t.dest_branch_id
                ) tr ON tr.branch_id = b.id
                WHERE b.company_id = ?
                  AND b.status = 'ACTIVE'
                """ + scope.sql("b.id") + """

                ORDER BY b.name, b.id
                """;

        List<BranchStockRowDto> rows = jdbc.query(sql, (rs, n) -> {
            var onHand = rs.getBigDecimal("on_hand");
            var reserved = rs.getBigDecimal("reserved");
            return new BranchStockRowDto(
                    rs.getString("uid"),
                    rs.getString("code"),
                    rs.getString("name"),
                    onHand,
                    reserved,
                    onHand.subtract(reserved),
                    rs.getBigDecimal("in_transit"),
                    Objects.equals(rs.getLong("id"), activeBranchId));
        }, companyId, product.id(), companyId, product.id(), companyId);

        return new BranchStockDto(product.uid(), product.code(), product.name(),
                product.unitName(), product.stockable(), rows);
    }

    private record Product(Long id, String uid, String code, String name, boolean stockable,
                           String unitName) {}
}
