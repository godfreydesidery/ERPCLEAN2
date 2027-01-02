package com.erp.modules.reporting.service;

import java.util.List;

/**
 * The checks behind the Set-up check page (ADR-0094). Each is a query giving one label per thing
 * found, for the company {@code :company}; no row means nothing is wrong. They only read.
 *
 * <p>The permissions are what it takes to open the screen the line links to and put it right there.
 * A person without all of them does not see the line.
 */
enum SetupCheck {

    COMPANY_DETAILS(List.of("COMPANY.MANAGE", "COMPANY.VIEW"), """
            SELECT v.label FROM companies c
            CROSS JOIN LATERAL (VALUES (1, 'TIN', c.tax_id), (2, 'Legal name', c.legal_name))
                 v(pos, label, entered)
            WHERE c.id = :company AND COALESCE(TRIM(v.entered), '') = ''
            ORDER BY v.pos
            """),

    VRN_MISSING(List.of("COMPANY.MANAGE", "COMPANY.VIEW"), """
            SELECT c.name FROM companies c
            WHERE c.id = :company AND c.vat_registered AND COALESCE(TRIM(c.vrn), '') = ''
            """),

    /** Below cost before VAT, not below it with VAT: a cost typed with VAT, or VAT not really due. */
    COST_WITH_VAT(List.of("COMPANY.MANAGE", "COMPANY.VIEW"), """
            WITH sold AS (
                SELECT i.uid, l.product_id, SUM(l.net_amount) AS net, SUM(l.gross_amount) AS gross
                FROM sales_invoices i JOIN sales_invoice_lines l ON l.invoice_id = i.id
                WHERE i.company_id = :company AND i.status = 'FINALISED'
                  AND i.finalised_at > now() - INTERVAL '30 days' AND l.vat_amount > 0
                GROUP BY i.uid, l.product_id),
            cost AS (
                SELECT m.source_document_uid AS uid, m.product_id, SUM(ABS(m.value_amount)) AS cost
                FROM stock_movements m
                WHERE m.company_id = :company AND m.movement_type = 'SALE_ISSUE'
                  AND m.occurred_at > now() - INTERVAL '31 days'
                GROUP BY m.source_document_uid, m.product_id),
            n AS (
                SELECT COUNT(*) AS lines,
                       COUNT(*) FILTER (WHERE s.net < c.cost AND s.gross >= c.cost) AS hit
                FROM sold s JOIN cost c ON c.uid = s.uid AND c.product_id = s.product_id
                WHERE c.cost > 0)
            SELECT hit || ' of ' || lines || ' sales' FROM n WHERE lines >= 20 AND hit * 2 > lines
            """),

    TAKINGS_IN_CASH(List.of("CASH.ACCOUNT.MANAGE", "CASH.VIEW"), """
            SELECT CASE p.tender_type WHEN 'CARD' THEN 'Card' ELSE 'Mobile money' END
            FROM sales_invoice_payments p
            WHERE p.company_id = :company AND p.tender_type IN ('CARD', 'MOBILE_MONEY')
              AND p.cash_bank_account_id IS NULL AND p.received_at > now() - INTERVAL '30 days'
              AND NOT EXISTS (SELECT 1 FROM pos_tender_accounts t
                              WHERE t.company_id = p.company_id AND t.tender_type = p.tender_type)
            GROUP BY p.tender_type ORDER BY p.tender_type
            """),

    /**
     * Shifts waiting for three days that their own cashier may not reconcile, while nobody else who
     * may has signed in for two weeks.
     */
    SHIFTS_NOBODY_CAN_RECONCILE(List.of("SALES.SETTINGS.MANAGE"), """
            SELECT s.session_number FROM pos_sessions s
            WHERE s.company_id = :company AND s.status = 'CLOSED'
              AND s.closed_at < now() - INTERVAL '3 days'
              AND NOT EXISTS (SELECT 1 FROM sales_settings x
                              WHERE x.company_id = s.company_id AND x.pos_allow_self_reconcile)
              AND NOT EXISTS (
                  SELECT 1 FROM user_role ur
                  JOIN app_users u ON u.id = ur.user_id AND u.status = 'ACTIVE'
                       AND u.last_login_at > now() - INTERVAL '14 days'
                  JOIN roles r ON r.id = ur.role_id AND r.status = 'ACTIVE'
                  JOIN role_permission rp ON rp.role_id = r.id
                  JOIN permissions p ON p.id = rp.permission_id AND p.code = 'POS.SESSION.RECONCILE'
                  WHERE ur.revoked_at IS NULL AND ur.company_id = s.company_id
                    AND (ur.branch_id IS NULL OR ur.branch_id = s.branch_id)
                    AND ur.user_id <> s.cashier_id)
            ORDER BY s.closed_at
            """),

    /** Running costs are the expense accounts outside cost of sales (StatementClassifier, 51xx). */
    NO_EXPENSE(List.of("CASH.ENTRY.RECORD"), """
            WITH spent AS (
                SELECT MAX(e.posting_date) AS last_on
                FROM journal_lines l
                JOIN journal_entries e ON e.id = l.entry_id
                JOIN chart_of_accounts a ON a.id = l.account_id
                WHERE l.company_id = :company AND a.account_type = 'EXPENSE'
                  AND a.account_code !~ '^51[0-9][0-9]([^0-9]|$)' AND l.debit_amount > 0
                  AND NOT e.reversed)
            SELECT CASE WHEN last_on IS NULL THEN 'None recorded yet'
                        ELSE 'Last one: ' || to_char(last_on, 'DD Mon YYYY') END
            FROM spent
            WHERE (last_on IS NULL OR last_on < CURRENT_DATE - 30)
              AND EXISTS (SELECT 1 FROM sales_invoices i WHERE i.company_id = :company
                          AND i.status = 'FINALISED' AND i.finalised_at < now() - INTERVAL '30 days')
              AND EXISTS (SELECT 1 FROM sales_invoices i WHERE i.company_id = :company
                          AND i.status = 'FINALISED' AND i.finalised_at > now() - INTERVAL '30 days')
            """),

    RECEIPTS_UNBILLED(List.of("AP.BILL.ENTER", "PURCHASE.GOODS_RECEIPT.VIEW"), """
            SELECT g.receipt_number FROM goods_receipts g
            WHERE g.company_id = :company AND g.status = 'RECEIVED'
              AND g.received_at < now() - INTERVAL '14 days'
              AND EXISTS (SELECT 1 FROM goods_receipt_lines l WHERE l.goods_receipt_id = g.id
                          AND l.line_cost_amount > 0
                          AND l.qty_in_base > COALESCE(l.returned_qty_in_base, 0))
              AND NOT EXISTS (SELECT 1 FROM goods_receipt_lines l
                              JOIN supplier_bill_lines b ON b.gr_line_uid = l.uid
                              WHERE l.goods_receipt_id = g.id AND b.company_id = g.company_id)
              AND NOT EXISTS (SELECT 1 FROM purchase_orders o
                              JOIN supplier_bills b ON b.purchase_order_uid = o.uid
                              WHERE o.id = g.purchase_order_id AND b.company_id = g.company_id
                                AND NOT EXISTS (SELECT 1 FROM supplier_bill_lines bl
                                                WHERE bl.supplier_bill_id = b.id
                                                  AND bl.gr_line_uid IS NOT NULL))
            ORDER BY g.received_at
            """),

    SOLD_NOT_STOCKED(List.of("PRODUCT.MANAGE", "PRODUCT.VIEW"), """
            SELECT p.name FROM products p
            JOIN sales_invoice_lines l ON l.product_id = p.id
            JOIN sales_invoices i ON i.id = l.invoice_id
            WHERE p.company_id = :company AND p.status = 'ACTIVE' AND p.type = 'GOODS'
              AND NOT p.stockable
              AND i.status = 'FINALISED' AND i.finalised_at > now() - INTERVAL '30 days'
              AND NOT EXISTS (SELECT 1 FROM product_components c WHERE c.composed_product_id = p.id)
              AND NOT EXISTS (SELECT 1 FROM boms b WHERE b.parent_product_id = p.id
                              AND b.status = 'ACTIVE')
            GROUP BY p.id, p.name HAVING COUNT(*) >= 5 ORDER BY COUNT(*) DESC, p.name
            """),

    /** An IMEI has 15 digits; "S/N" and "Serial no" announce another kind of number. */
    SERIAL_IN_NAME(List.of("PRODUCT.MANAGE", "PRODUCT.VIEW"), """
            SELECT p.name FROM products p
            WHERE p.company_id = :company AND p.status = 'ACTIVE' AND NOT p.serial_tracked
              AND (p.name ~ '(^|[^0-9])[0-9]{15}([^0-9]|$)'
                   OR p.name ~* '(^|[^a-z])(imei|s/n|serial ?(no|number))[ .:#-]+[a-z0-9]*[0-9]')
            ORDER BY p.name
            """),

    /** Shown for two months after the opening stock, so that it does not stay for ever. */
    OPENING_STOCK_CORRECTED(List.of("STOCK.COUNT.VIEW"), """
            WITH opened AS (
                SELECT product_id, MIN(occurred_at) AS opened_at FROM stock_movements
                WHERE company_id = :company AND reason_code = 'OPENING_STOCK' GROUP BY product_id),
            fixed AS (
                SELECT COUNT(DISTINCT m.product_id) AS n
                FROM stock_movements m JOIN opened o ON o.product_id = m.product_id
                WHERE m.company_id = :company AND m.movement_type = 'ADJUSTMENT'
                  AND m.reason_code <> 'OPENING_STOCK'
                  AND m.occurred_at BETWEEN o.opened_at AND o.opened_at + INTERVAL '14 days'),
            total AS (SELECT COUNT(*) AS n, MIN(opened_at) AS first_at FROM opened)
            SELECT f.n || ' of ' || t.n || ' products' FROM fixed f, total t
            WHERE f.n >= 10 AND f.n * 5 >= t.n AND t.first_at > now() - INTERVAL '60 days'
            """),

    NO_SELLING_PRICE(List.of("PRODUCT.MANAGE", "PRODUCT.VIEW"), """
            SELECT p.name FROM products p
            WHERE p.company_id = :company AND p.status = 'ACTIVE' AND p.sellable
              AND NOT EXISTS (SELECT 1 FROM product_prices x WHERE x.product_id = p.id AND x.amount > 0
                              AND (x.effective_to IS NULL OR x.effective_to >= CURRENT_DATE))
            ORDER BY p.name
            """),

    /** A week's grace; people who sign in with a till PIN only are left out. */
    NEVER_SIGNED_IN(List.of("USER.VIEW"), """
            SELECT u.username FROM app_users u
            JOIN user_company uc ON uc.user_id = u.id AND uc.revoked_at IS NULL
            WHERE uc.company_id = :company AND u.status = 'ACTIVE' AND NOT u.is_root
              AND u.last_login_at IS NULL AND u.pos_pin_hash IS NULL
              AND u.created_at < now() - INTERVAL '7 days'
            ORDER BY u.username
            """),

    /** Others have an account, yet one account sold, received and reconciled everything. */
    ONE_ACCOUNT_DOES_ALL(List.of("USER.VIEW"), """
            WITH did AS (
                SELECT 1 AS job, finalised_by AS who FROM sales_invoices
                WHERE company_id = :company AND status = 'FINALISED'
                  AND finalised_at > now() - INTERVAL '30 days'
                UNION ALL SELECT 2, received_by FROM goods_receipts
                WHERE company_id = :company AND status = 'RECEIVED'
                  AND received_at > now() - INTERVAL '30 days'
                UNION ALL SELECT 3, reconciled_by FROM pos_sessions
                WHERE company_id = :company AND reconciled_at > now() - INTERVAL '30 days')
            SELECT u.username FROM app_users u
            WHERE u.id = (SELECT MIN(who) FROM did HAVING MIN(who) = MAX(who)
                          AND COUNT(*) FILTER (WHERE job = 1) >= 50
                          AND COUNT(*) FILTER (WHERE job = 2) > 0)
              AND (SELECT COUNT(*) FROM user_company uc JOIN app_users o ON o.id = uc.user_id
                   WHERE uc.company_id = :company AND uc.revoked_at IS NULL
                     AND o.status = 'ACTIVE' AND NOT o.is_root) > 1
            """);

    private final List<String> permissions;
    private final String sql;

    SetupCheck(List<String> permissions, String sql) {
        this.permissions = permissions;
        this.sql = sql;
    }

    List<String> permissions() {
        return permissions;
    }

    String sql() {
        return sql;
    }
}
