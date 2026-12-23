package com.erp.modules.reporting.service;

import com.erp.modules.reporting.domain.dto.PackAgeingRowDto;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Receivables and payables by days past due, in the base currency, for the management pack
 * (G-60). The same open-item sets the AR and AP ageing screens read; this one adds them up in the
 * base currency at each document's booked rate, so the pack has one figure per bucket.
 *
 * <p>Scalar SQL (no other module's entity); company first, then the caller's branch scope.
 */
@Component
@Transactional(readOnly = true)
public class AgeingSummaryQuery {

    static final List<String> BUCKETS = List.of(
            "Not yet due", "1–30 days", "31–60 days", "61–90 days", "Over 90 days");

    private static final String BUCKET_SQL = """
            CASE WHEN due_date >= CAST(? AS date) THEN 0
                 WHEN CAST(? AS date) - due_date <= 30 THEN 1
                 WHEN CAST(? AS date) - due_date <= 60 THEN 2
                 WHEN CAST(? AS date) - due_date <= 90 THEN 3
                 ELSE 4 END""";

    private final JdbcTemplate jdbc;

    public AgeingSummaryQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Five rows, one per bucket, zero-filled. */
    public List<PackAgeingRowDto> summary(Long companyId, StatementScope scope, LocalDate asAt) {
        BigDecimal[] ar = buckets(companyId, scope, asAt, "ar_invoices",
                "status IN ('OPEN','PARTIAL')");
        BigDecimal[] ap = buckets(companyId, scope, asAt, "supplier_bills",
                "status IN ('MATCHED','APPROVED','PARTIALLY_PAID')");
        List<PackAgeingRowDto> rows = new ArrayList<>(BUCKETS.size());
        for (int i = 0; i < BUCKETS.size(); i++) {
            rows.add(new PackAgeingRowDto(BUCKETS.get(i), ar[i], ap[i]));
        }
        return rows;
    }

    private BigDecimal[] buckets(Long companyId, StatementScope scope, LocalDate asAt,
                                 String table, String openPredicate) {
        Date at = Date.valueOf(asAt);
        List<Object> params = new ArrayList<>(List.of(at, at, at, at, companyId));
        String sql = "SELECT " + BUCKET_SQL + " AS bucket,"
                + " SUM(COALESCE(base_outstanding_amount, outstanding_amount * fx_rate))"
                + " FROM " + table
                + " WHERE company_id = ? AND " + openPredicate
                + CashForecastQuery.branchSql(scope, "branch_id", params)
                + " GROUP BY 1";
        BigDecimal[] out = new BigDecimal[BUCKETS.size()];
        java.util.Arrays.fill(out, BigDecimal.ZERO);
        jdbc.query(sql, rs -> {
            int b = rs.getInt(1);
            BigDecimal v = rs.getBigDecimal(2);
            if (b >= 0 && b < out.length && v != null) {
                out[b] = out[b].add(v);
            }
        }, params.toArray());
        return out;
    }
}
