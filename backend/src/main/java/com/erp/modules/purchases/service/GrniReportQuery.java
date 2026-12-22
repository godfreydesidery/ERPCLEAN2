package com.erp.modules.purchases.service;

import com.erp.modules.purchases.domain.dto.GrniReportDto;
import com.erp.modules.purchases.domain.dto.GrniRowDto;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.BranchReadScope;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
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
 * Goods Received Not Invoiced — GRNI (B-15 / F-18): goods that came in on a GRN and have not been
 * billed by the supplier yet, line by line, so the accountant can chase the bills (and the input VAT
 * that only a bill can claim) and reconcile the GRNI account at month end.
 *
 * <h2>What "billed" means</h2>
 * The quantity a supplier bill line claims against the receipt line it names ({@code
 * supplier_bill_lines.gr_line_uid}), summed over every bill that is past DRAFT — held, matched,
 * approved or paid. That is exactly the rule the bill match applies when it refuses to bill a receipt
 * line twice ({@code SupplierBillLineRepository.sumBilledQtyOnOtherBills}). The purchase-order
 * billing columns are NOT used: nothing writes them.
 *
 * <p>Unbilled = received − returned to the supplier since − billed, in the unit printed on the GRN.
 * Lines with nothing left unbilled are not listed. Only RECEIVED (finalised, not voided) receipts
 * count. Value is unbilled × the receipt's unit cost, excluding VAT; it is shown only to a caller who
 * may see stock values (the controller decides), and the total is base-currency rows only.
 *
 * <p>Read-only; scalar native SQL — bills, suppliers and branches belong to other modules.
 */
@Component
@Transactional(readOnly = true)
public class GrniReportQuery {

    private static final int QTY_SCALE   = 6;
    private static final int MONEY_SCALE = 2;

    private final JdbcTemplate          jdbc;
    private final ScopeGuard            scopeGuard;
    private final BranchReadGuard       branchGuard;
    private final PurchaseReportSupport support;

    public GrniReportQuery(JdbcTemplate jdbc, ScopeGuard scopeGuard, BranchReadGuard branchGuard,
                           PurchaseReportSupport support) {
        this.jdbc        = jdbc;
        this.scopeGuard  = scopeGuard;
        this.branchGuard = branchGuard;
        this.support     = support;
    }

    /**
     * @param fromDate    optional: receipts received on or after this date
     * @param toDate      optional: receipts received on or before this date
     * @param showValues  false hides unit cost and every value (the caller lacks the value permission)
     */
    public GrniReportDto report(Long companyId, LocalDate fromDate, LocalDate toDate,
                                String branchUid, String supplierUid, boolean showValues) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);
        if (fromDate != null && toDate != null && toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("The end date cannot be earlier than the start date.");
        }

        PurchaseReportSupport.Company company = support.loadCompany(companyId);
        LocalDate today = LocalDate.now(company.zone());

        PurchaseReportSupport.Ref branch =
                support.resolve("branches", "name", branchUid, companyId, "Branch");
        BranchReadScope scope =
                branchGuard.readScope(principal, companyId, branch != null ? branch.id() : null);
        PurchaseReportSupport.Ref supplier =
                support.resolve("suppliers", "display_name", supplierUid, companyId, "Supplier");

        List<Object> params = new ArrayList<>();
        params.add(companyId);   // billed
        params.add(companyId);   // gr
        StringBuilder filterSql = new StringBuilder(scope.sql("gr.branch_id"));
        if (branch != null) {
            filterSql.append(" AND gr.branch_id = ?");
            params.add(branch.id());
        }
        if (supplier != null) {
            filterSql.append(" AND gr.supplier_id = ?");
            params.add(supplier.id());
        }
        if (fromDate != null) {
            filterSql.append(" AND gr.received_at >= ?");
            params.add(company.startOf(fromDate));
        }
        if (toDate != null) {
            filterSql.append(" AND gr.received_at < ?");
            params.add(company.endOf(toDate));
        }

        String sql = """
                WITH billed AS (
                    SELECT l.gr_line_uid       AS gr_line_uid,
                           SUM(l.billed_qty)   AS qty
                    FROM supplier_bill_lines l
                    JOIN supplier_bills b ON b.id = l.supplier_bill_id
                    WHERE l.company_id = ?
                      AND l.gr_line_uid IS NOT NULL
                      AND b.status <> 'DRAFT'
                    GROUP BY l.gr_line_uid
                ),
                g AS (
                    SELECT gr.uid                AS grn_uid,
                           gr.receipt_number     AS grn_number,
                           gr.received_at        AS received_at,
                           s.code                AS supplier_code,
                           s.display_name        AS supplier_name,
                           br.name               AS branch_name,
                           grl.line_no           AS line_no,
                           grl.product_code      AS product_code,
                           grl.product_name      AS product_name,
                           grl.unit_name         AS unit_name,
                           grl.received_qty      AS received_qty,
                           CASE WHEN grl.qty_in_base > 0
                                THEN grl.returned_qty_in_base * grl.received_qty / grl.qty_in_base
                                ELSE 0 END       AS returned_qty,
                           COALESCE(billed.qty, 0) AS billed_qty,
                           grl.unit_cost_amount  AS unit_cost,
                           grl.currency          AS currency
                    FROM goods_receipt_lines grl
                    JOIN goods_receipts gr ON gr.id = grl.goods_receipt_id
                    LEFT JOIN billed         ON billed.gr_line_uid = grl.uid
                    LEFT JOIN suppliers s    ON s.id = gr.supplier_id
                    LEFT JOIN branches  br   ON br.id = gr.branch_id
                    WHERE gr.company_id = ?
                      AND gr.status = 'RECEIVED'""" + filterSql + """

                )
                SELECT * FROM g
                WHERE g.received_qty - g.returned_qty - g.billed_qty > 0.000001
                ORDER BY g.received_at, g.grn_number, g.line_no
                """;

        String base = company.baseCurrency();
        List<GrniRowDto> rows = jdbc.query(sql, (rs, rowNum) -> {
            BigDecimal received = rs.getBigDecimal("received_qty");
            BigDecimal returned = rs.getBigDecimal("returned_qty")
                    .setScale(QTY_SCALE, RoundingMode.HALF_UP);
            BigDecimal billed   = rs.getBigDecimal("billed_qty");
            BigDecimal unbilled = received.subtract(returned).subtract(billed);
            BigDecimal unitCost = rs.getBigDecimal("unit_cost");
            Timestamp at = rs.getTimestamp("received_at");
            LocalDate receivedOn = at != null
                    ? at.toInstant().atZone(company.zone()).toLocalDate() : null;
            return new GrniRowDto(
                    rs.getString("grn_number"),
                    rs.getString("grn_uid"),
                    receivedOn != null ? receivedOn.toString() : null,
                    rs.getString("supplier_code"),
                    rs.getString("supplier_name"),
                    rs.getString("branch_name"),
                    rs.getString("product_code"),
                    rs.getString("product_name"),
                    rs.getString("unit_name"),
                    received, returned, billed, unbilled,
                    showValues ? unitCost : null,
                    showValues ? unbilled.multiply(unitCost)
                            .setScale(MONEY_SCALE, RoundingMode.HALF_UP) : null,
                    rs.getString("currency"),
                    receivedOn != null ? Math.max(0, ChronoUnit.DAYS.between(receivedOn, today)) : 0);
        }, params.toArray());

        Set<String> receipts = new HashSet<>();
        BigDecimal total = BigDecimal.ZERO;
        long otherCcy = 0;
        for (GrniRowDto r : rows) {
            receipts.add(r.grnUid());
            if (base.equals(r.currency())) {
                if (r.unbilledValue() != null) {
                    total = total.add(r.unbilledValue());
                }
            } else {
                otherCcy++;
            }
        }

        return new GrniReportDto(
                company.header(),
                fromDate != null ? fromDate.toString() : null,
                toDate != null ? toDate.toString() : null,
                branch != null ? branch.name() : null,
                supplier != null ? supplier.name() : null,
                base, showValues, rows, receipts.size(),
                showValues ? total : null,
                otherCcy,
                Instant.now().toString());
    }
}
