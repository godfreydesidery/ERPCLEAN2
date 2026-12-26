package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.RestaurantKitchenSpeedDto;
import com.erp.modules.sales.domain.dto.RestaurantKitchenSpeedDto.Row;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kitchen speed (RST-G27): minutes from an item being sent ({@code sent_at}) to it being marked
 * ready at its prep station ({@code ready_at}), per station, per day and overall. Items sent in the
 * window count; voided items and add-ons (child lines, timed with their parent) are left out.
 *
 * <p>Read-only. Same window, branch rule and branch filter as the other restaurant reports
 * ({@link RestaurantReportQuery#window}).
 */
@Component
@Transactional(readOnly = true)
public class RestaurantKitchenSpeedQuery {

    private static final String NO_STATION = "No station";

    private final JdbcTemplate          jdbc;
    private final RestaurantReportQuery reports;

    public RestaurantKitchenSpeedQuery(JdbcTemplate jdbc, RestaurantReportQuery reports) {
        this.jdbc    = jdbc;
        this.reports = reports;
    }

    public RestaurantKitchenSpeedDto kitchenSpeed(Long companyId, LocalDate fromDate,
                                                  LocalDate toDate, String branchUid) {
        RestaurantReportQuery.Window w =
                reports.window(companyId, fromDate, toDate, null, branchUid, "l.branch_id");

        String lines = """
                SELECT COALESCE(st.name, '%s') AS station,
                       to_char(l.sent_at AT TIME ZONE ?, 'YYYY-MM-DD') AS day,
                       CASE WHEN l.ready_at IS NOT NULL
                            THEN EXTRACT(EPOCH FROM (l.ready_at - l.sent_at)) / 60.0 END AS minutes
                FROM restaurant_order_lines l
                LEFT JOIN prep_stations st ON st.id = l.prep_station_id
                WHERE l.company_id = ?
                  AND l.sent_at >= ? AND l.sent_at < ?
                  AND l.status <> 'VOIDED'
                  AND l.parent_line_id IS NULL
                  AND l.sent_at <> l.created_at
                """.formatted(NO_STATION) + w.filterSql();

        List<Row> stations = group(lines, "station", w, companyId);
        List<Row> days = group(lines, "day", w, companyId);
        List<Row> total = group(lines, "'TOTAL'", w, companyId);
        return new RestaurantKitchenSpeedDto(w.header().dto(), fromDate.toString(),
                toDate.toString(), w.branchName(), stations, days,
                total.isEmpty() ? new Row("TOTAL", 0, 0, null, null, null) : total.get(0),
                Instant.now().toString());
    }

    /** {@code key} is a column of {@code lines} or a constant — never caller input. */
    private List<Row> group(String lines, String key, RestaurantReportQuery.Window w,
                            Long companyId) {
        List<Object> params = new ArrayList<>();
        params.add(w.zone().getId());
        params.add(companyId);
        params.add(w.from());
        params.add(w.to());
        params.addAll(w.params());
        String sql = "WITH x AS (" + lines + ")\n" + """
                SELECT %1$s AS label,
                       COUNT(*)                                        AS sent,
                       COUNT(minutes)                                  AS ready,
                       ROUND(CAST(AVG(minutes) AS NUMERIC), 1)         AS avg_minutes,
                       ROUND(CAST(percentile_cont(0.5) WITHIN GROUP (ORDER BY CAST(minutes AS DOUBLE PRECISION))
                             AS NUMERIC), 1)                           AS median_minutes,
                       ROUND(CAST(MAX(minutes) AS NUMERIC), 1)         AS max_minutes
                FROM x
                GROUP BY 1
                ORDER BY 1
                """.formatted(key);
        return jdbc.query(sql, (rs, n) -> new Row(rs.getString("label"), rs.getLong("sent"),
                rs.getLong("ready"), rs.getBigDecimal("avg_minutes"),
                rs.getBigDecimal("median_minutes"), rs.getBigDecimal("max_minutes")),
                params.toArray());
    }
}
