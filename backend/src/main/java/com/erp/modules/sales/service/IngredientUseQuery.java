package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.IngredientUseReportDto;
import com.erp.modules.sales.domain.dto.IngredientUseReportDto.Row;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ingredient use (ADR-0085 B-5), for every item that moved or was counted in the period.
 *
 * <p>Closing is today's stock less what moved after the period, and opening is closing less what
 * moved in it, read in one statement: only the movements since the start date are touched, never the
 * whole history, and opening plus movements equals closing by construction.
 *
 * <p>Expected use is what recipes took at the moment of each sale, net of returns and voids, so a
 * recipe changed later does not rewrite the past; for a kitchen batch it is what the recipe planned.
 * Everything not otherwise named (counts, losses, a batch that used more than planned) is left in
 * the difference.
 */
@Component
@Transactional(readOnly = true)
public class IngredientUseQuery {

    private static final String SQL = """
            WITH moved AS (
                SELECT m.product_id,
                       SUM(m.quantity) FILTER (WHERE m.occurred_at >= ?) AS later,
                       SUM(m.quantity) FILTER (WHERE m.occurred_at < ?)  AS net,
                       SUM(m.quantity) FILTER (WHERE m.occurred_at < ? AND (m.movement_type IN
                           ('GOODS_RECEIPT', 'GOODS_RECEIPT_REVERSAL', 'PURCHASE_RETURN',
                            'PRODUCTION_RECEIPT', 'PRODUCTION_RECEIPT_REVERSAL', 'OPENING_BALANCE')
                           OR (m.movement_type = 'ADJUSTMENT'
                               AND m.reason_code IN ('OPENING_STOCK', 'RECEIPT_CORRECTION'))))
                                                                         AS received,
                       SUM(m.quantity) FILTER (WHERE m.occurred_at < ?
                           AND m.movement_type IN ('TRANSFER_IN', 'TRANSFER_OUT')) AS transfers,
                       -SUM(CASE WHEN bl.id IS NULL THEN m.quantity
                                 ELSE bl.planned_quantity * SIGN(m.quantity) END)
                           FILTER (WHERE m.occurred_at < ? AND m.movement_type IN
                           ('SALE_ISSUE', 'SALE_REVERSAL', 'PRODUCTION_ISSUE',
                            'PRODUCTION_ISSUE_REVERSAL', 'ISSUE_TO_PROJECT'))      AS expected,
                       -SUM(m.quantity) FILTER (WHERE m.occurred_at < ?
                           AND m.movement_type = 'ADJUSTMENT' AND m.reason_code = 'WASTE') AS waste,
                       -SUM(m.quantity) FILTER (WHERE m.occurred_at < ?
                           AND m.movement_type = 'ADJUSTMENT'
                           AND m.reason_code = 'STAFF_MEAL')                       AS staff,
                       COUNT(*) FILTER (WHERE m.occurred_at < ?)                   AS moves
                  FROM stock_movements m
                  LEFT JOIN kitchen_batches kb
                         ON m.source_document_type = 'KITCHEN_BATCH'
                        AND m.movement_type IN ('PRODUCTION_ISSUE', 'PRODUCTION_ISSUE_REVERSAL')
                        AND kb.uid = m.source_document_uid AND kb.company_id = m.company_id
                  LEFT JOIN kitchen_batch_lines bl
                         ON bl.kitchen_batch_id = kb.id AND bl.product_id = m.product_id
                 WHERE m.company_id = ? AND m.occurred_at >= ? %1$s
                 GROUP BY m.product_id
            ), counted AS (
                SELECT DISTINCT cl.product_id
                  FROM stock_counts m
                  JOIN stock_count_lines cl ON cl.stock_count_id = m.id
                 WHERE m.company_id = ? AND m.status = 'POSTED'
                   AND m.posted_at >= ? AND m.posted_at < ?
                   AND COALESCE(cl.recounted_qty, cl.counted_qty) IS NOT NULL %1$s
            ), listed AS (
                SELECT product_id FROM moved WHERE moves > 0
                UNION SELECT product_id FROM counted
            ), held AS (
                SELECT m.product_id, SUM(m.quantity) AS qty
                  FROM stock_on_hand m
                 WHERE m.company_id = ? AND m.product_id IN (SELECT product_id FROM listed) %1$s
                 GROUP BY m.product_id
            )
            SELECT p.uid, p.name, u.name AS unit_name,
                   COALESCE(h.qty, 0) - COALESCE(v.later, 0) AS closing,
                   COALESCE(v.net, 0) AS net, COALESCE(v.received, 0) AS received,
                   COALESCE(v.transfers, 0) AS transfers, COALESCE(v.expected, 0) AS expected,
                   COALESCE(v.waste, 0) AS waste, COALESCE(v.staff, 0) AS staff,
                   (c.product_id IS NOT NULL) AS counted,
                   (SELECT MAX(s.avg_cost) FROM stock_on_hand s
                     WHERE s.company_id = p.company_id AND s.product_id = p.id) AS avg_cost
              FROM listed l
              JOIN products p ON p.id = l.product_id AND p.company_id = ?
              LEFT JOIN units_of_measure u ON u.id = p.base_unit_id
              LEFT JOIN moved v ON v.product_id = l.product_id
              LEFT JOIN held h ON h.product_id = l.product_id
              LEFT JOIN counted c ON c.product_id = l.product_id
            """;

    private final JdbcTemplate          jdbc;
    private final RestaurantReportQuery reports;

    public IngredientUseQuery(JdbcTemplate jdbc, RestaurantReportQuery reports) {
        this.jdbc = jdbc;
        this.reports = reports;
    }

    /** @param category optional; "(no department)" finds the items that have none */
    public IngredientUseReportDto ingredientUse(Long companyId, LocalDate from, LocalDate to,
                                                String branchUid, String category) {
        RestaurantReportQuery.Window w =
                reports.window(companyId, from, to, null, branchUid, "m.branch_id");
        String wanted = category == null || category.isBlank() ? null : category.trim();

        List<Object> params = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            params.add(w.to());
        }
        params.addAll(List.of(companyId, w.from()));
        params.addAll(w.params());
        params.addAll(List.of(companyId, w.from(), w.to()));
        params.addAll(w.params());
        params.add(companyId);
        params.addAll(w.params());
        params.add(companyId);
        String sql = SQL.formatted(w.filterSql());
        if (wanted != null) {
            sql += " WHERE LOWER(" + RestaurantReportQuery.departmentOf("p") + ") = ?";
            params.add(wanted.toLowerCase(Locale.ROOT));
        }
        List<Row> rows = jdbc.query(sql + " ORDER BY LOWER(p.name), p.id",
                (rs, n) -> row(rs), params.toArray());

        BigDecimal value = rows.stream().map(Row::differenceValue).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new IngredientUseReportDto(w.header().dto(), from.toString(), to.toString(),
                branchUid, wanted, w.header().baseCurrency(), rows,
                new IngredientUseReportDto.Totals(value), Instant.now().toString());
    }

    private static Row row(ResultSet rs) throws SQLException {
        BigDecimal closing = rs.getBigDecimal("closing");
        BigDecimal net = rs.getBigDecimal("net");
        BigDecimal received = rs.getBigDecimal("received");
        BigDecimal transfers = rs.getBigDecimal("transfers");
        BigDecimal expected = rs.getBigDecimal("expected");
        BigDecimal waste = rs.getBigDecimal("waste");
        BigDecimal staff = rs.getBigDecimal("staff");
        BigDecimal avg = rs.getBigDecimal("avg_cost");
        BigDecimal opening = closing.subtract(net);
        BigDecimal actual = opening.add(received).add(transfers).subtract(closing);
        BigDecimal difference = actual.subtract(expected).subtract(waste).subtract(staff);
        return new Row(rs.getString("uid"), rs.getString("name"), rs.getString("unit_name"),
                opening, received, transfers, closing, actual, expected, waste, staff, difference,
                avg == null ? null
                        : difference.multiply(avg).setScale(4, RoundingMode.HALF_UP),
                rs.getBoolean("counted"));
    }
}
