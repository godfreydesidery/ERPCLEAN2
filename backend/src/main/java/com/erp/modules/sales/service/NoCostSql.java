package com.erp.modules.sales.service;

import com.erp.modules.stock.service.RecipeUse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Sold goods that recorded no cost (ADR-0091, ADR-0093): one rule for every sales report, so that
 * they cannot disagree.
 *
 * <p>Goods that are not kept in stock and are no recipe move nothing when sold, so the sale records
 * no cost. Counted as unknown, like stock that was never costed: a zero would show the whole sale as
 * profit. Left out: services (their cost is none), recipe dishes and kits (their ingredients carry
 * the cost, by today's recipe or by the note on the movement when the recipe has gone since) and
 * lines given free or at no price, which add no margin.
 *
 * <p>Fixed aliases: {@code i} invoice, {@code l} sold line, {@code p} the line's product.
 */
final class NoCostSql {

    private NoCostSql() {}

    /** The predicate. {@code docUid} is the document the line's stock movements would point at. */
    static String noCostRecorded(String docUid) {
        return " AND l.net_amount > 0 AND p.type = 'GOODS' AND p.stockable = FALSE"
                + " AND NOT EXISTS (SELECT 1 FROM product_components pc"
                + " WHERE pc.composed_product_id = p.id)"
                + " AND NOT EXISTS (SELECT 1 FROM boms bm"
                + " WHERE bm.parent_product_id = p.id AND bm.status = 'ACTIVE')"
                + " AND NOT EXISTS (SELECT 1 FROM stock_movements sm WHERE sm.company_id = i.company_id"
                + " AND sm.source_document_uid = " + docUid
                + " AND (sm.product_id = l.product_id OR " + RecipeUse.SQL_DISH_ID + " = l.product_id))";
    }

    /**
     * How many sold and returned lines of each product recorded no cost. A return takes the sale back
     * in its own window, so its cost is unknown there too.
     *
     * @param filterSql extra filters on {@code i} and {@code p}, bound by {@code filterParams}
     */
    static Map<Long, Long> linesByProduct(JdbcTemplate jdbc, Long companyId, Object from, Object to,
                                          String filterSql, List<Object> filterParams) {
        List<Object> params = new ArrayList<>(List.of(companyId, from, to));
        params.addAll(filterParams);
        String sold = "SELECT l.product_id AS product_id, COUNT(*) AS items"
                + " FROM sales_invoices i JOIN sales_invoice_lines l ON l.invoice_id = i.id"
                + " JOIN products p ON p.id = l.product_id"
                + " WHERE i.company_id = ? AND i.status = 'FINALISED'"
                + " AND i.finalised_at >= ? AND i.finalised_at < ? " + filterSql
                + noCostRecorded(DeliveryInvoiceCostSql.ISSUE_DOC_UID) + " GROUP BY l.product_id";
        String returned = "SELECT l.product_id AS product_id, COUNT(*) AS items "
                + PosReturnSql.RETURNED_FROM + " JOIN products p ON p.id = l.product_id"
                + " WHERE rt.company_id = ? AND rt.created_at >= ? AND rt.created_at < ? " + filterSql
                + noCostRecorded("rt.uid") + " GROUP BY l.product_id";
        Map<Long, Long> lines = new HashMap<>();
        for (String sql : List.of(sold, returned)) {
            jdbc.query(sql, rs -> {
                lines.merge(rs.getLong("product_id"), rs.getLong("items"), Long::sum);
            }, params.toArray());
        }
        return lines;
    }
}
