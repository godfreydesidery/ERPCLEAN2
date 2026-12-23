package com.erp.modules.sales.service;

/**
 * SQL fragments for costing a sales invoice that was raised from a sales order's delivery.
 *
 * <p>Such an invoice ({@code origin = 'SALES_ORDER'} with a {@code source_delivery_uid}) moves no
 * stock itself: {@code DeliveryIssueStockHandler} posts the SALE_ISSUE movements with
 * {@code source_document_uid} = the DELIVERY's uid. Joining movements to invoices on the invoice
 * uid alone therefore finds nothing and the report shows a cost of 0 (a 100% margin). The cost is
 * read from the delivery's movements instead, scaled to the share of the delivery this invoice
 * bills ({@code LEAST(1, invoiced qty / delivered qty)} per product), so a delivery invoiced in
 * several invoices is never costed twice. A movement with no value still counts as unvalued, so the
 * margin reads as unknown rather than 0.
 *
 * <p>Fragments assume the aliases: {@code sm} (stock_movements), {@code i} (sales_invoices).
 * {@link #JOINS} introduces {@code il} (invoiced base qty per invoice+product) and {@code dq}
 * (delivered base qty per delivery+product); both are grouped, so they add no rows.
 */
final class DeliveryInvoiceCostSql {

    private DeliveryInvoiceCostSql() {}

    /** True for an invoice raised from a delivery. */
    static final String IS_DELIVERY_INVOICE =
            "(i.origin = 'SALES_ORDER' AND i.source_delivery_uid IS NOT NULL)";

    /** The document whose SALE_ISSUE movements carry this invoice's cost. */
    static final String ISSUE_DOC_UID =
            "CASE WHEN " + IS_DELIVERY_INVOICE + " THEN i.source_delivery_uid ELSE i.uid END";

    /** Share of a movement's cost this invoice bills (1 for every non-delivery invoice). */
    static final String SHARE = "CASE WHEN " + IS_DELIVERY_INVOICE
            + " AND il.q IS NOT NULL AND dq.q > 0 THEN LEAST(1, il.q / dq.q) ELSE 1 END";

    /** Joins {@code il} and {@code dq}; place after {@code FROM stock_movements sm JOIN sales_invoices i}. */
    static final String JOINS =
            " LEFT JOIN (SELECT invoice_id, product_id, SUM(qty_in_base) AS q"
            + " FROM sales_invoice_lines GROUP BY invoice_id, product_id) il"
            + " ON il.invoice_id = i.id AND il.product_id = sm.product_id"
            + " LEFT JOIN (SELECT d.uid AS duid, dl.product_id, SUM(dl.qty_delivered_base) AS q"
            + " FROM deliveries d JOIN delivery_lines dl ON dl.delivery_id = d.id"
            + " GROUP BY d.uid, dl.product_id) dq"
            + " ON dq.duid = i.source_delivery_uid AND dq.product_id = sm.product_id ";
}
