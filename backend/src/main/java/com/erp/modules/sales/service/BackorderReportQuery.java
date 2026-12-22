package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.BackorderReportDto;
import com.erp.modules.sales.domain.dto.BackorderRowDto;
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
 * Backorders (PSL-09): every line of a CONFIRMED or PARTIALLY_FULFILLED sales order with quantity
 * still to deliver — {@code qty_ordered_base − qty_fulfilled_base}, the counter delivery confirmation
 * keeps. Next to it, the stock on hand at the order's branch now (every location, before other
 * orders' reservations) so the office can see which backorders could ship today. Drop-ship lines
 * show no on-hand figure: the supplier ships those.
 *
 * <p>Read-only. Branch scope follows the report rule ({@link BranchReadGuard}): a branch-limited
 * caller sees their assigned branches only.
 */
@Component
@Transactional(readOnly = true)
public class BackorderReportQuery {

    private final JdbcTemplate            jdbc;
    private final ScopeGuard              scopeGuard;
    private final BranchReadGuard         branchGuard;
    private final FulfilmentReportSupport support;

    public BackorderReportQuery(JdbcTemplate jdbc, ScopeGuard scopeGuard,
                                BranchReadGuard branchGuard, FulfilmentReportSupport support) {
        this.jdbc        = jdbc;
        this.scopeGuard  = scopeGuard;
        this.branchGuard = branchGuard;
        this.support     = support;
    }

    public BackorderReportDto report(Long companyId, String branchUid, String customerUid) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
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
        StringBuilder filter = new StringBuilder(scope.sql("so.branch_id"));
        if (branch != null) {
            filter.append(" AND so.branch_id = ?");
            params.add(branch.id());
        }
        if (customer != null) {
            filter.append(" AND so.customer_id = ?");
            params.add(customer.id());
        }

        String sql = """
                SELECT so.uid                   AS order_uid,
                       so.order_number          AS order_number,
                       so.order_date            AS order_date,
                       COALESCE(sol.requested_date, so.requested_delivery_date) AS requested_date,
                       so.status                AS status,
                       c.code                   AS customer_code,
                       c.display_name           AS customer_name,
                       b.name                   AS branch_name,
                       sol.product_code         AS product_code,
                       sol.product_name         AS product_name,
                       COALESCE(NULLIF(TRIM(u.symbol), ''), u.code) AS unit_label,
                       sol.qty_ordered_base     AS ordered,
                       sol.qty_fulfilled_base   AS delivered,
                       CASE WHEN sol.fulfilment_mode = 'DROP_SHIP' THEN NULL
                            ELSE COALESCE((SELECT SUM(soh.quantity) FROM stock_on_hand soh
                                           WHERE soh.company_id = so.company_id
                                             AND soh.branch_id  = so.branch_id
                                             AND soh.product_id = sol.product_id), 0)
                       END                      AS on_hand
                FROM sales_order_lines sol
                JOIN sales_orders so    ON so.id = sol.sales_order_id
                LEFT JOIN customers c   ON c.id = so.customer_id
                LEFT JOIN branches b    ON b.id = so.branch_id
                LEFT JOIN products p    ON p.id = sol.product_id
                LEFT JOIN units_of_measure u ON u.id = p.base_unit_id
                WHERE so.company_id = ?
                  AND so.status IN ('CONFIRMED', 'PARTIALLY_FULFILLED')
                  AND sol.qty_ordered_base - sol.qty_fulfilled_base > 0""" + filter + """

                ORDER BY so.order_date, so.order_number, sol.line_no
                """;

        List<BackorderRowDto> rows = jdbc.query(sql, (rs, n) -> {
            LocalDate ordered = toLocal(rs.getDate("order_date"));
            LocalDate requested = toLocal(rs.getDate("requested_date"));
            return new BackorderRowDto(
                    rs.getString("order_number"),
                    rs.getString("order_uid"),
                    ordered != null ? ordered.toString() : null,
                    requested != null ? requested.toString() : null,
                    rs.getString("status"),
                    rs.getString("customer_code"),
                    rs.getString("customer_name"),
                    rs.getString("branch_name"),
                    rs.getString("product_code"),
                    rs.getString("product_name"),
                    rs.getString("unit_label"),
                    rs.getBigDecimal("ordered"),
                    rs.getBigDecimal("delivered"),
                    rs.getBigDecimal("ordered").subtract(rs.getBigDecimal("delivered")),
                    rs.getBigDecimal("on_hand"),
                    ordered != null ? Math.max(0, ChronoUnit.DAYS.between(ordered, today)) : 0);
        }, params.toArray());

        Set<String> orders = new HashSet<>();
        rows.forEach(r -> orders.add(r.orderUid()));
        return new BackorderReportDto(company.header(),
                branch != null ? branch.name() : null,
                customer != null ? customer.name() : null,
                rows, orders.size(), Instant.now().toString());
    }

    private static LocalDate toLocal(Date d) {
        return d != null ? d.toLocalDate() : null;
    }
}
