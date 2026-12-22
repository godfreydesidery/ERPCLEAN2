package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.DeliveredNotInvoicedDto;
import com.erp.modules.sales.domain.dto.DeliveredNotInvoicedRowDto;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.BranchReadScope;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Delivered but not invoiced (S-02): every CONFIRMED delivery line whose goods have left but are not
 * all billed yet — {@code qty_delivered_base − qty_invoiced_base}, the same balance "Invoice this
 * delivery" bills ({@code DeliveryLine.openInvoiceQtyBase}). The counter is kept by the invoice step
 * and given back when such an invoice is voided, so the list is current.
 *
 * <p>Read-only. Branch scope follows the report rule ({@link BranchReadGuard}): a branch-limited
 * caller sees their assigned branches only.
 */
@Component
@Transactional(readOnly = true)
public class DeliveredNotInvoicedQuery {

    private final JdbcTemplate            jdbc;
    private final ScopeGuard              scopeGuard;
    private final BranchReadGuard         branchGuard;
    private final FulfilmentReportSupport support;

    public DeliveredNotInvoicedQuery(JdbcTemplate jdbc, ScopeGuard scopeGuard,
                                     BranchReadGuard branchGuard, FulfilmentReportSupport support) {
        this.jdbc        = jdbc;
        this.scopeGuard  = scopeGuard;
        this.branchGuard = branchGuard;
        this.support     = support;
    }

    public DeliveredNotInvoicedDto report(Long companyId, LocalDate fromDate, LocalDate toDate,
                                          String branchUid, String customerUid) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        if (fromDate != null && toDate != null && toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("The end date cannot be earlier than the start date.");
        }
        FulfilmentReportSupport.Company company = support.loadCompany(companyId);
        LocalDate today = LocalDate.now(company.zone());

        FulfilmentReportSupport.Ref branch =
                support.resolve("branches", "name", branchUid, companyId, "Branch");
        BranchReadScope scope =
                branchGuard.readScope(principal, companyId, branch != null ? branch.id() : null);
        FulfilmentReportSupport.Ref customer =
                support.resolve("customers", "display_name", customerUid, companyId, "Customer");

        List<Object> params = new ArrayList<>();
        params.add(companyId);
        StringBuilder filter = new StringBuilder(scope.sql("d.branch_id"));
        if (branch != null) {
            filter.append(" AND d.branch_id = ?");
            params.add(branch.id());
        }
        if (customer != null) {
            filter.append(" AND d.customer_id = ?");
            params.add(customer.id());
        }
        if (fromDate != null) {
            filter.append(" AND d.delivery_date >= ?");
            params.add(fromDate);
        }
        if (toDate != null) {
            filter.append(" AND d.delivery_date <= ?");
            params.add(toDate);
        }

        String sql = """
                SELECT d.uid                    AS delivery_uid,
                       d.delivery_number        AS delivery_number,
                       d.delivery_date          AS delivery_date,
                       so.uid                   AS order_uid,
                       so.order_number          AS order_number,
                       c.code                   AS customer_code,
                       c.display_name           AS customer_name,
                       b.name                   AS branch_name,
                       dl.product_code          AS product_code,
                       dl.product_name          AS product_name,
                       COALESCE(NULLIF(TRIM(u.symbol), ''), u.code) AS unit_label,
                       dl.qty_delivered_base    AS delivered,
                       dl.qty_invoiced_base     AS invoiced,
                       dl.returned_qty_base     AS returned
                FROM delivery_lines dl
                JOIN deliveries d       ON d.id = dl.delivery_id
                LEFT JOIN sales_orders so ON so.id = d.sales_order_id
                LEFT JOIN customers c   ON c.id = d.customer_id
                LEFT JOIN branches b    ON b.id = d.branch_id
                LEFT JOIN products p    ON p.id = dl.product_id
                LEFT JOIN units_of_measure u ON u.id = p.base_unit_id
                WHERE d.company_id = ?
                  AND d.status = 'CONFIRMED'
                  AND dl.qty_delivered_base - dl.qty_invoiced_base > 0""" + filter + """

                ORDER BY d.delivery_date, d.delivery_number, dl.line_no
                """;

        List<DeliveredNotInvoicedRowDto> rows = jdbc.query(sql, (rs, n) -> {
            Date day = rs.getDate("delivery_date");
            LocalDate delivered = day != null ? day.toLocalDate() : null;
            return new DeliveredNotInvoicedRowDto(
                    rs.getString("delivery_number"),
                    rs.getString("delivery_uid"),
                    delivered != null ? delivered.toString() : null,
                    rs.getString("order_number"),
                    rs.getString("order_uid"),
                    rs.getString("customer_code"),
                    rs.getString("customer_name"),
                    rs.getString("branch_name"),
                    rs.getString("product_code"),
                    rs.getString("product_name"),
                    rs.getString("unit_label"),
                    rs.getBigDecimal("delivered"),
                    rs.getBigDecimal("invoiced"),
                    rs.getBigDecimal("returned"),
                    rs.getBigDecimal("delivered").subtract(rs.getBigDecimal("invoiced")),
                    delivered != null ? Math.max(0, ChronoUnit.DAYS.between(delivered, today)) : 0);
        }, params.toArray());

        Set<String> deliveries = new HashSet<>();
        rows.forEach(r -> deliveries.add(r.deliveryUid()));
        return new DeliveredNotInvoicedDto(company.header(),
                fromDate != null ? fromDate.toString() : null,
                toDate != null ? toDate.toString() : null,
                branch != null ? branch.name() : null,
                customer != null ? customer.name() : null,
                rows, deliveries.size(), Instant.now().toString());
    }
}
