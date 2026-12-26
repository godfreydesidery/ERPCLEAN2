package com.erp.modules.sales.service;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * What a customer has been promised on credit but does not owe in receivables yet (ADR-0084 C-4).
 * Each amount is in exactly one place as it moves on: the order line until it is invoiced (delivered
 * or not), the draft invoice, the finalised invoice until its receivable is written.
 */
@Component
public class OpenCreditDocumentsQuery {

    /**
     * An invoice draft takes its quantity off the order line ({@code qty_invoiced_base}) the moment
     * it is raised, so ordered less invoiced covers undelivered and delivered goods alike. A
     * cancelled order still owes what had been delivered.
     *
     * <p>The receivable is written by the outbox, so a finalised invoice is only missing from it
     * while its event waits or has failed: the partial indexes on those two states keep this small.
     */
    private static final String SQL = """
            SELECT d.currency AS currency, SUM(d.amount) AS amount FROM (
                SELECT so.currency AS currency,
                       ROUND(GREATEST(CASE WHEN so.status = 'CANCELLED' THEN l.qty_fulfilled_base
                                           ELSE l.qty_ordered_base END - l.qty_invoiced_base, 0)
                             * l.gross_amount / NULLIF(l.qty_ordered_base, 0), 4) AS amount
                FROM sales_orders so
                JOIN sales_order_lines l ON l.sales_order_id = so.id
                WHERE so.company_id = ? AND so.customer_id = ? AND so.id <> ?
                  AND so.status IN ('CONFIRMED', 'PARTIALLY_FULFILLED', 'FULFILLED',
                                    'PARTIALLY_INVOICED', 'CANCELLED')
                UNION ALL
                SELECT si.currency, GREATEST(si.gross_total_amount - COALESCE((
                           SELECT SUM(p.amount - COALESCE(p.change_amount, 0))
                           FROM sales_invoice_payments p WHERE p.invoice_id = si.id), 0), 0)
                FROM sales_invoices si
                WHERE si.company_id = ? AND si.customer_id = ? AND si.id <> ?
                  AND si.status = 'DRAFT'
                UNION ALL
                SELECT CASE WHEN COALESCE(si.fx_rate, 1) <> 1 THEN co.base_currency
                            ELSE si.currency END,
                       GREATEST(si.gross_total_amount - COALESCE((
                           SELECT SUM(p.amount - COALESCE(p.change_amount, 0))
                           FROM sales_invoice_payments p WHERE p.invoice_id = si.id), 0), 0)
                           * COALESCE(si.fx_rate, 1)
                FROM (SELECT e.aggregate_id FROM domain_events e
                      WHERE e.status = 'PENDING' AND e.company_id = ?
                        AND e.event_type = 'SALE.FINALISED'
                      UNION
                      SELECT e.aggregate_id FROM domain_events e
                      WHERE e.status = 'FAILED' AND e.company_id = ?
                        AND e.event_type = 'SALE.FINALISED') waiting
                JOIN sales_invoices si ON si.id = waiting.aggregate_id
                JOIN companies co ON co.id = si.company_id
                WHERE si.company_id = ? AND si.customer_id = ? AND si.id <> ?
                  AND si.status = 'FINALISED'
                  AND NOT EXISTS (SELECT 1 FROM ar_invoices ar
                                  WHERE ar.company_id = si.company_id
                                    AND ar.source_invoice_uid = si.uid)
            ) d
            GROUP BY d.currency
            HAVING SUM(d.amount) <> 0
            ORDER BY d.currency
            """;

    private final JdbcTemplate jdbc;

    public OpenCreditDocumentsQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Amounts by currency; the caller has already checked the company.
     *
     * @param exceptOrderId   the order being checked, or null
     * @param exceptInvoiceId the invoice being checked, or null
     */
    public Map<String, BigDecimal> byCurrency(Long companyId, Long customerId, Long exceptOrderId,
                                              Long exceptInvoiceId) {
        long order = exceptOrderId != null ? exceptOrderId : -1L;
        long invoice = exceptInvoiceId != null ? exceptInvoiceId : -1L;
        Map<String, BigDecimal> amounts = new LinkedHashMap<>();
        jdbc.query(SQL, rs -> {
            amounts.put(rs.getString("currency"), rs.getBigDecimal("amount"));
        }, companyId, customerId, order, companyId, customerId, invoice,
                companyId, companyId, companyId, customerId, invoice);
        return amounts;
    }
}
