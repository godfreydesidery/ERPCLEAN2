package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.OffersReportDto;
import com.erp.modules.sales.domain.dto.OffersReportRowDto;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * What each offer sold in a period (ADR-0086). Sold lines are dated by the sale, returned ones by the
 * return (ADR-0072), and both are converted at the rate stamped on the invoice. Cost is the sale's
 * stock movement shared over its lines of the same product by quantity.
 */
@Component
@Transactional(readOnly = true)
public class OffersReportQuery {

    private final JdbcTemplate jdbc;
    private final ScopeGuard scopeGuard;
    private final BranchReadGuard branchGuard;

    public OffersReportQuery(JdbcTemplate jdbc, ScopeGuard scopeGuard,
            BranchReadGuard branchGuard) {
        this.jdbc = jdbc;
        this.scopeGuard = scopeGuard;
        this.branchGuard = branchGuard;
    }

    public OffersReportDto report(Long companyId, LocalDate fromDate, LocalDate toDate,
            String branchUid, boolean costVisible) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        if (fromDate == null || toDate == null) {
            throw new IllegalArgumentException("Choose the dates this report should cover.");
        }
        if (toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("The end date cannot be before the start date.");
        }

        String[] company = jdbc.query(
                "SELECT base_currency, time_zone FROM companies WHERE id = ?",
                (rs, n) -> new String[] {rs.getString(1), rs.getString(2)}, companyId)
                .stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Company not found."));
        ZoneId zone = ZoneId.of(company[1] != null ? company[1] : "Africa/Dar_es_Salaam");
        OffsetDateTime from = fromDate.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime to = toDate.plusDays(1).atStartOfDay(zone).toOffsetDateTime();

        Long branchId = null;
        if (branchUid != null && !branchUid.isBlank()) {
            branchId = jdbc.query("SELECT id FROM branches WHERE uid = ? AND company_id = ?",
                    (rs, n) -> rs.getLong(1), branchUid, companyId)
                    .stream().findFirst()
                    .orElseThrow(() -> new NotFoundException("Branch not found."));
        }
        String filter = branchGuard.readScope(principal, companyId, branchId).sql("i.branch_id");
        if (branchId != null) {
            filter += " AND i.branch_id = " + branchId.longValue();
        }

        List<OffersReportRowDto> rows = rows(companyId, from, to, filter, costVisible);

        BigDecimal saving = BigDecimal.ZERO;
        BigDecimal sales = BigDecimal.ZERO;
        BigDecimal cost = costVisible ? BigDecimal.ZERO : null;
        for (OffersReportRowDto row : rows) {
            saving = saving.add(row.savingAmount());
            sales = sales.add(row.salesAmount());
            // One unknown cost makes the total unknown: a part total would overstate the margin.
            cost = cost == null || row.costAmount() == null ? null : cost.add(row.costAmount());
        }
        return new OffersReportDto(company[0], rows, saving, sales, cost,
                cost == null ? null : sales.subtract(cost));
    }

    private List<OffersReportRowDto> rows(Long companyId, OffsetDateTime from, OffsetDateTime to,
            String filter, boolean costVisible) {
        int scale = BaseCurrencySql.baseScale(jdbc, companyId);
        String saving = BaseCurrencySql.toBase(BaseCurrencySql.offerSavingFace(), "i.fx_rate", scale);
        String returnedSaving = BaseCurrencySql.toBase("ROUND(" + BaseCurrencySql.offerSavingFace()
                + " * rl.qty_returned / l.quantity, " + BaseCurrencySql.INVOICE_SCALE_SQL + ")",
                "i.fx_rate", scale);

        String sold = "SELECT l.promotion_id AS offer_id, i.id AS invoice_id, l.qty_in_base AS qty,\n"
                + saving + " AS saving, "
                + BaseCurrencySql.toBase("l.net_amount", "i.fx_rate", scale) + " AS net,\n"
                + "ROUND(COALESCE(c.value, 0) * l.qty_in_base / NULLIF((SELECT SUM(x.qty_in_base)"
                + " FROM sales_invoice_lines x WHERE x.invoice_id = i.id"
                + " AND x.product_id = l.product_id), 0), " + scale + ") AS cost,\n"
                + "COALESCE(c.unknown, 0) AS unknown\n"
                + """
                FROM sales_invoice_lines l
                JOIN sales_invoices i ON i.id = l.invoice_id
                LEFT JOIN LATERAL (
                    SELECT SUM(ABS(sm.value_amount)) AS value,
                           COUNT(*) FILTER (WHERE sm.value_amount IS NULL) AS unknown
                    FROM stock_movements sm
                    WHERE sm.company_id = i.company_id AND sm.movement_type = 'SALE_ISSUE'
                      AND sm.source_document_uid = i.uid AND sm.product_id = l.product_id) c ON TRUE
                WHERE i.company_id = ? AND i.status = 'FINALISED' AND l.promotion_id IS NOT NULL
                  AND i.finalised_at >= ? AND i.finalised_at < ?
                """ + filter;

        String returned = "SELECT l.promotion_id, CAST(NULL AS BIGINT), -rl.qty_returned_base,\n"
                + "-" + returnedSaving + ", -" + PosReturnSql.net(scale) + ",\n"
                + "-ROUND(COALESCE(c.value, 0) * rl.qty_returned_base / NULLIF((SELECT"
                + " SUM(y.qty_returned_base) FROM pos_sale_return_lines y"
                + " JOIN sales_invoice_lines yl ON yl.id = y.sales_invoice_line_id"
                + " WHERE y.pos_sale_return_id = rt.id AND yl.product_id = l.product_id), 0), "
                + scale + "),\n"
                + "COALESCE(c.unknown, 0)\n"
                + PosReturnSql.RETURNED_FROM
                + """
                LEFT JOIN LATERAL (
                    SELECT SUM(ABS(sm.value_amount)) AS value,
                           COUNT(*) FILTER (WHERE sm.value_amount IS NULL) AS unknown
                    FROM stock_movements sm
                    WHERE sm.company_id = rt.company_id AND sm.movement_type = 'SALE_REVERSAL'
                      AND sm.source_document_type = 'POS_SALE_RETURN'
                      AND sm.source_document_uid = rt.uid AND sm.product_id = l.product_id) c ON TRUE
                WHERE rt.company_id = ? AND l.promotion_id IS NOT NULL
                  AND rt.created_at >= ? AND rt.created_at < ?
                """ + filter;

        String sql = "SELECT o.id, o.uid, o.code, o.name, COUNT(DISTINCT t.invoice_id) AS times,\n"
                + "SUM(t.qty) AS qty, SUM(t.saving) AS saving, SUM(t.net) AS net,\n"
                + "SUM(COALESCE(t.cost, 0)) AS cost, SUM(t.unknown) AS unknown\n"
                + "FROM (" + sold + "\nUNION ALL\n" + returned + ") t\n"
                + "JOIN promotions o ON o.id = t.offer_id AND o.company_id = ?\n"
                + "GROUP BY o.id, o.uid, o.code, o.name ORDER BY saving DESC, o.code";

        List<Object> params = new ArrayList<>(
                List.of(companyId, from, to, companyId, from, to, companyId));
        return jdbc.query(sql, (rs, n) -> {
            BigDecimal net = rs.getBigDecimal("net");
            BigDecimal cost = costVisible && rs.getLong("unknown") == 0
                    ? rs.getBigDecimal("cost") : null;
            return new OffersReportRowDto(rs.getLong("id"), rs.getString("uid"),
                    rs.getString("code"), rs.getString("name"), rs.getLong("times"),
                    rs.getBigDecimal("qty"), rs.getBigDecimal("saving"), net, cost,
                    cost == null ? null : net.subtract(cost));
        }, params.toArray());
    }
}
