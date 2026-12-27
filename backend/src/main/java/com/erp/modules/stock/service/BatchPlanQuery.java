package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.entity.StockMovement;
import com.erp.modules.stock.domain.enums.MovementType;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Reads, for {@link StockBatchLedger}, which batches a document named and which sale a return belongs
 * to (ADR-0083). Company-scoped scalar reads of other modules' tables, never their entities.
 */
@Component
class BatchPlanQuery {

    private static final String SALES_INVOICE = "SALES_INVOICE";
    private static final String DELIVERY = "DELIVERY";

    private final JdbcTemplate jdbc;

    BatchPlanQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Batch number to quantity in base units, in the order chosen; empty when none were named. */
    Map<String, BigDecimal> plannedLots(StockMovement m) {
        String type = m.getSourceDocumentType();
        if (type == null) {
            return Map.of();
        }
        if (m.getMovementType() == MovementType.SALE_ISSUE && SALES_INVOICE.equals(type)) {
            return lots(m, """
                    SELECT b.lot_number, sum(b.qty_in_base) FROM sale_line_batches b
                      JOIN sales_invoice_lines l ON l.id = b.sales_invoice_line_id
                      JOIN sales_invoices d ON d.id = l.invoice_id
                     WHERE b.company_id = ? AND d.uid = ? AND b.product_id = ?
                     GROUP BY b.lot_number ORDER BY min(b.id)
                    """);
        }
        if (m.getMovementType() == MovementType.SALE_ISSUE && DELIVERY.equals(type)) {
            return lots(m, """
                    SELECT b.lot_number, sum(b.qty_in_base) FROM sale_line_batches b
                      JOIN delivery_lines l ON l.id = b.delivery_line_id
                      JOIN deliveries d ON d.id = l.delivery_id
                     WHERE b.company_id = ? AND d.uid = ? AND b.product_id = ?
                     GROUP BY b.lot_number ORDER BY min(b.id)
                    """);
        }
        if (m.getMovementType() == MovementType.TRANSFER_OUT && "STOCK_TRANSFER".equals(type)) {
            return lots(m, """
                    SELECT l.lot_number, sum(l.qty_transferred_base) FROM stock_transfer_lines l
                      JOIN stock_transfers d ON d.id = l.stock_transfer_id
                     WHERE d.company_id = ? AND d.uid = ? AND l.product_id = ?
                       AND l.lot_number IS NOT NULL
                     GROUP BY l.lot_number ORDER BY min(l.id)
                    """);
        }
        if (m.getMovementType() == MovementType.PURCHASE_RETURN) {
            return lots(m, """
                    SELECT g.lot_number, sum(l.returned_qty_in_base) FROM purchase_return_lines l
                      JOIN purchase_returns d ON d.id = l.purchase_return_id
                      JOIN goods_receipt_lines g ON g.id = l.goods_receipt_line_id
                     WHERE d.company_id = ? AND d.uid = ? AND l.product_id = ?
                       AND btrim(g.lot_number) <> ''
                     GROUP BY g.lot_number ORDER BY min(l.id)
                    """);
        }
        return Map.of();
    }

    /** The movement's document, plus the sale it returns and that sale's other returns. */
    List<String> documentsBehind(StockMovement m) {
        String uid = m.getSourceDocumentUid();
        String type = String.valueOf(m.getSourceDocumentType());
        List<String> found = switch (type) {
            case "POS_SALE_RETURN" -> jdbc.queryForList("""
                    SELECT i.uid FROM pos_sale_returns r JOIN sales_invoices i
                        ON i.id = r.sales_invoice_id WHERE r.company_id = ? AND r.uid = ?
                    UNION
                    SELECT o.uid FROM pos_sale_returns r JOIN pos_sale_returns o
                        ON o.sales_invoice_id = r.sales_invoice_id WHERE r.company_id = ? AND r.uid = ?
                    """, String.class, m.getCompanyId(), uid, m.getCompanyId(), uid);
            case SALES_INVOICE -> jdbc.queryForList("""
                    SELECT r.uid FROM pos_sale_returns r JOIN sales_invoices i
                        ON i.id = r.sales_invoice_id WHERE r.company_id = ? AND i.uid = ?
                    """, String.class, m.getCompanyId(), uid);
            case "SALES_RETURN" -> jdbc.queryForList("""
                    SELECT delivery_uid FROM sales_returns WHERE company_id = ? AND uid = ?
                    UNION
                    SELECT o.uid FROM sales_returns r JOIN sales_returns o
                        ON o.delivery_uid = r.delivery_uid WHERE r.company_id = ? AND r.uid = ?
                    """, String.class, m.getCompanyId(), uid, m.getCompanyId(), uid);
            default -> List.of();
        };
        List<String> all = new java.util.ArrayList<>(found);
        if (!all.contains(uid)) {
            all.add(uid);
        }
        return all;
    }

    private Map<String, BigDecimal> lots(StockMovement m, String sql) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        jdbc.query(sql, rs -> {
            out.merge(rs.getString(1).trim(), rs.getBigDecimal(2), BigDecimal::add);
        }, m.getCompanyId(), m.getSourceDocumentUid(), m.getProductId());
        return out;
    }
}
