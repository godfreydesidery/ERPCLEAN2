package com.erp.modules.notifications.service;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Batches in stock that have expired or are inside their warning window (ADR-0083): the product's
 * window, else the company's. Company-scoped scalar SQL over other modules' tables.
 */
@Component
public class NearExpiryQuery {

    public record Batch(String batchUid, Long branchId, String productName, String lotNumber,
                        LocalDate expiryDate, BigDecimal qty) {
    }

    private final JdbcTemplate jdbc;

    public NearExpiryQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Earliest expiry first. */
    public List<Batch> due(Long companyId, LocalDate today) {
        return jdbc.query("""
                SELECT sb.uid, sb.branch_id, p.name, sb.lot_number, sb.expiry_date, sb.qty_on_hand
                  FROM stock_batches sb
                  JOIN products p ON p.id = sb.product_id
                  LEFT JOIN sales_settings s ON s.company_id = sb.company_id
                 WHERE sb.company_id = ? AND sb.qty_on_hand > 0
                   AND sb.expiry_date <= CAST(? AS date)
                       + COALESCE(p.near_expiry_days, s.near_expiry_days, 90)
                 ORDER BY sb.expiry_date, sb.id
                """,
                (rs, n) -> new Batch(rs.getString(1), rs.getLong(2), rs.getString(3),
                        rs.getString(4), rs.getDate(5).toLocalDate(), rs.getBigDecimal(6)),
                companyId, Date.valueOf(today));
    }
}
