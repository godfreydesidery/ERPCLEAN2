package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.SerialSearchDto;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.domain.SerialNumbers;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Where did this phone come from, and is it still under warranty?" (ADR-0078). Reads the caller's
 * active company only, by SQL so no other module's entity is imported.
 */
@Component
public class SerialSearchQuery {

    /** Supplier and cost are purchasing information: whoever may read goods receipts sees them. */
    static final String COST_PERMISSION = "PURCHASE.GOODS_RECEIPT.VIEW";

    private static final String UNITS = """
            SELECT ss.serial_number, ss.product_id, ss.serial_status, ss.issued_document_uid,
                   p.uid AS product_uid, p.code AS product_code, p.name AS product_name,
                   b.name AS branch_name, l.name AS location_name,
                   gr.receipt_number, gr.received_at, s.display_name AS supplier_name,
                   c.unit_cost, c.currency
            FROM stock_serials ss
            JOIN products p ON p.id = ss.product_id
            JOIN branches b ON b.id = ss.branch_id
            LEFT JOIN stock_locations l ON l.id = ss.location_id
            LEFT JOIN goods_receipts gr ON gr.uid = ss.received_document_uid
                                       AND gr.company_id = ss.company_id
            LEFT JOIN suppliers s ON s.id = gr.supplier_id
            LEFT JOIN LATERAL (
                SELECT ROUND(SUM(gl.line_cost_amount) / SUM(gl.qty_in_base), 4) AS unit_cost,
                       MIN(gl.currency) AS currency
                FROM goods_receipt_lines gl
                WHERE gl.goods_receipt_id = gr.id AND gl.product_id = ss.product_id
            ) c ON true
            WHERE ss.company_id = ? AND ss.serial_number = ?
            ORDER BY p.name
            """;

    private static final String SALES = """
            SELECT CASE WHEN i.id IS NOT NULL THEN 'INVOICE' ELSE 'DELIVERY' END AS document_type,
                   COALESCE(i.uid, d.uid) AS document_uid,
                   COALESCE(i.invoice_number, d.delivery_number) AS document_number,
                   i.finalised_at, d.delivery_date, b.name AS branch_name,
                   cu.display_name AS customer_name, x.warranty_months, x.warranty_until,
                   x.released_reason, x.released_at
            FROM sold_serials x
            JOIN branches b ON b.id = x.branch_id
            LEFT JOIN sales_invoice_lines il ON il.id = x.sales_invoice_line_id
            LEFT JOIN sales_invoices i       ON i.id = il.invoice_id
            LEFT JOIN delivery_lines dl      ON dl.id = x.delivery_line_id
            LEFT JOIN deliveries d           ON d.id = dl.delivery_id
            LEFT JOIN customers cu           ON cu.id = COALESCE(i.customer_id, d.customer_id)
            WHERE x.company_id = ? AND x.product_id = ? AND x.serial_number = ?
              AND (i.id IS NULL OR i.status <> 'DRAFT')
            ORDER BY x.id DESC
            """;

    private final JdbcTemplate jdbc;
    private final PermissionResolver permissions;
    private final ScopeGuard scopeGuard;
    private final CompanyCalendar calendar;

    public SerialSearchQuery(JdbcTemplate jdbc, PermissionResolver permissions,
                             ScopeGuard scopeGuard, CompanyCalendar calendar) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.scopeGuard = scopeGuard;
        this.calendar = calendar;
    }

    /** Units with exactly this number, either letter case; empty when there is none. */
    @Transactional(readOnly = true)
    public List<SerialSearchDto> search(String serialNumber) {
        RequestContext.Principal caller = RequestContext.get();
        Long companyId = caller == null ? null : caller.companyId();
        if (companyId == null) {
            throw new ForbiddenException("Select a company before searching.");
        }
        scopeGuard.assertCanActIn(caller, companyId);
        String number = SerialNumbers.normalise(serialNumber);
        if (number == null || number.isEmpty()) {
            throw new IllegalArgumentException("Enter an IMEI / serial number.");
        }
        boolean showCost = permissions.hasPermission(caller, COST_PERMISSION,
                System.currentTimeMillis());
        return jdbc.query(UNITS, (rs, n) -> unit(rs, companyId, showCost), companyId, number);
    }

    private SerialSearchDto unit(ResultSet rs, Long companyId, boolean showCost) throws SQLException {
        long productId = rs.getLong("product_id");
        String number = rs.getString("serial_number");
        List<SerialSearchDto.Sale> sales = jdbc.query(SALES, (s, n) -> sale(s, companyId),
                companyId, productId, number);
        // The stock row follows the sale through the outbox, so a sale made a second ago still reads
        // IN_STOCK there. A live sale it has not left on yet means it is sold.
        String leftOn = rs.getString("issued_document_uid");
        boolean sold = !"IN_STOCK".equals(rs.getString("serial_status")) || sales.stream()
                .anyMatch(s -> s.releasedReason() == null && !s.documentUid().equals(leftOn));
        BigDecimal cost = showCost ? rs.getBigDecimal("unit_cost") : null;
        return new SerialSearchDto(number, rs.getString("product_uid"), productId,
                rs.getString("product_code"), rs.getString("product_name"),
                sold ? "SOLD" : "IN_STOCK", rs.getString("branch_name"),
                sold ? null : rs.getString("location_name"),
                rs.getString("receipt_number"), day(companyId, rs.getTimestamp("received_at")),
                showCost ? rs.getString("supplier_name") : null, cost,
                cost == null ? null : rs.getString("currency"), sales);
    }

    private SerialSearchDto.Sale sale(ResultSet rs, Long companyId) throws SQLException {
        java.sql.Date delivered = rs.getDate("delivery_date");
        java.sql.Date until = rs.getDate("warranty_until");
        int months = rs.getInt("warranty_months");
        Integer warrantyMonths = rs.wasNull() ? null : months;
        return new SerialSearchDto.Sale(rs.getString("document_type"), rs.getString("document_uid"),
                rs.getString("document_number"),
                delivered != null ? delivered.toLocalDate()
                        : day(companyId, rs.getTimestamp("finalised_at")),
                rs.getString("branch_name"), rs.getString("customer_name"), warrantyMonths,
                until == null ? null : until.toLocalDate(), rs.getString("released_reason"),
                day(companyId, rs.getTimestamp("released_at")));
    }

    private LocalDate day(Long companyId, Timestamp at) {
        return at == null ? null : calendar.dateOf(companyId, at.toInstant());
    }
}
