package com.erp.modules.stock.service;

import java.sql.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Read-only lookups the stock count screen and its report need in bulk: every barcode of the
 * counted products (so a line can be found by scanning), and the display names printed on the
 * report head (branch, location, people).
 *
 * <p>Plain SQL, one round trip per question — a FULL count can hold thousands of lines, so a
 * per-product service call is not an option. Every query is tenant-filtered by the caller's
 * company id; the caller has already passed the count's own scope check.
 */
@Component
public class StockCountReadQuery {

    private final JdbcTemplate jdbc;

    public StockCountReadQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** productId → its barcodes, primary first. Products with none are absent from the map. */
    public Map<Long, List<String>> barcodesByProduct(Long companyId, Collection<Long> productIds) {
        Map<Long, List<String>> out = new HashMap<>();
        if (productIds == null || productIds.isEmpty()) {
            return out;
        }
        Long[] ids = productIds.toArray(new Long[0]);
        jdbc.query(con -> {
                    var ps = con.prepareStatement("""
                            SELECT product_id, barcode
                            FROM product_barcodes
                            WHERE company_id = ? AND product_id = ANY (?)
                            ORDER BY product_id, is_primary DESC, barcode
                            """);
                    Array arr = con.createArrayOf("bigint", ids);
                    ps.setLong(1, companyId);
                    ps.setArray(2, arr);
                    return ps;
                },
                rs -> {
                    out.computeIfAbsent(rs.getLong("product_id"), k -> new ArrayList<>())
                            .add(rs.getString("barcode"));
                });
        return out;
    }

    /** The branch's name, or null. */
    public String branchName(Long companyId, Long branchId) {
        if (branchId == null) {
            return null;
        }
        List<String> rows = jdbc.queryForList(
                "SELECT name FROM branches WHERE id = ? AND company_id = ?",
                String.class, branchId, companyId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** The location's "CODE — Name", or null. */
    public String locationLabel(Long companyId, Long locationId) {
        if (locationId == null) {
            return null;
        }
        List<String> rows = jdbc.queryForList("""
                SELECT CASE WHEN code IS NULL OR code = '' THEN name
                            ELSE code || ' — ' || name END
                FROM stock_locations WHERE id = ? AND company_id = ?
                """, String.class, locationId, companyId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** A user's display name, or null. Users are not company-scoped rows; the id comes from our own count. */
    public String userName(Long userId) {
        if (userId == null) {
            return null;
        }
        List<String> rows = jdbc.queryForList(
                "SELECT display_name FROM app_users WHERE id = ?", String.class, userId);
        return rows.isEmpty() ? null : rows.get(0);
    }
}
