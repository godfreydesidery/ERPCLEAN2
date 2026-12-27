package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.RestaurantDeliveriesReportDto;
import com.erp.modules.sales.domain.dto.RestaurantReservationsReportDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The deliveries and bookings reports (ADR-0085 C-5). Company, dates and branch scope come from
 * {@link RestaurantReportQuery#window}, like the other restaurant reports.
 */
@Component
@Transactional(readOnly = true)
public class RestaurantBookingReportQuery {

    private final JdbcTemplate          jdbc;
    private final RestaurantReportQuery reports;

    public RestaurantBookingReportQuery(JdbcTemplate jdbc, RestaurantReportQuery reports) {
        this.jdbc    = jdbc;
        this.reports = reports;
    }

    public RestaurantDeliveriesReportDto deliveries(Long companyId, LocalDate from, LocalDate to,
                                                    String branchUid) {
        var w = reports.window(companyId, from, to, null, branchUid, "d.branch_id");
        List<Object> params = new ArrayList<>(List.of(companyId, w.from(), w.to()));
        params.addAll(w.params());
        // Minutes are summed, not averaged, so the total line is the average over every delivery.
        record Raw(String uid, String name, long orders, long delivered, long returned,
                   BigDecimal fees, BigDecimal minutes) {}
        List<Raw> raw = jdbc.query("""
                SELECT r.uid, r.name, COUNT(*) AS orders,
                       COUNT(*) FILTER (WHERE d.status = 'DELIVERED') AS delivered,
                       COUNT(*) FILTER (WHERE d.status = 'RETURNED') AS returned,
                       COALESCE(SUM(d.fee_amount) FILTER (
                           WHERE d.status <> 'RETURNED' AND o.status <> 'CANCELLED'), 0) AS fees,
                       COALESCE(SUM(EXTRACT(EPOCH FROM (d.delivered_at - d.sent_out_at)) / 60.0)
                           FILTER (WHERE d.status = 'DELIVERED'), 0) AS minutes
                FROM restaurant_deliveries d
                JOIN restaurant_orders o ON o.id = d.restaurant_order_id
                JOIN restaurant_riders r ON r.id = d.rider_id
                WHERE d.company_id = ? AND d.sent_out_at >= ? AND d.sent_out_at < ?
                """ + w.filterSql() + """

                GROUP BY r.id, r.uid, r.name
                ORDER BY r.name, r.id
                """,
                (rs, i) -> new Raw(rs.getString("uid"), rs.getString("name"), rs.getLong("orders"),
                        rs.getLong("delivered"), rs.getLong("returned"), rs.getBigDecimal("fees"),
                        rs.getBigDecimal("minutes")),
                params.toArray());
        var total = raw.stream().reduce(
                new Raw(null, "TOTAL", 0, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO),
                (a, b) -> new Raw(null, "TOTAL", a.orders + b.orders, a.delivered + b.delivered,
                        a.returned + b.returned, a.fees.add(b.fees), a.minutes.add(b.minutes)));
        java.util.function.Function<Raw, RestaurantDeliveriesReportDto.Row> row =
                r -> new RestaurantDeliveriesReportDto.Row(r.uid, r.name, r.orders, r.delivered,
                        r.returned, r.fees, r.delivered == 0 ? null
                                : r.minutes.divide(BigDecimal.valueOf(r.delivered), 1,
                                        RoundingMode.HALF_UP));
        return new RestaurantDeliveriesReportDto(w.header().dto(), from.toString(), to.toString(),
                w.branchName(), w.header().baseCurrency(), raw.stream().map(row).toList(),
                row.apply(total), Instant.now().toString());
    }

    public RestaurantReservationsReportDto reservations(Long companyId, LocalDate from,
                                                        LocalDate to, String branchUid) {
        var w = reports.window(companyId, from, to, null, branchUid, "x.branch_id");
        String zone = w.header().zone().getId();
        List<Object> params = new ArrayList<>();
        for (int half = 0; half < 2; half++) {
            params.add(zone);
            params.addAll(List.of(companyId, w.from(), w.to()));
            params.addAll(w.params());
        }
        List<RestaurantReservationsReportDto.Row> rows = jdbc.query("""
                WITH e AS (
                    SELECT to_char(x.reserved_from AT TIME ZONE ?, 'YYYY-MM-DD') AS day, x.status AS kind,
                           x.party_size AS guests, CAST(0 AS NUMERIC) AS amount
                    FROM restaurant_reservations x
                    WHERE x.company_id = ? AND x.reserved_from >= ? AND x.reserved_from < ? %1$s
                    UNION ALL
                    SELECT to_char(x.created_at AT TIME ZONE ?, 'YYYY-MM-DD'), 'D_' || x.entry_type,
                           0, x.amount
                    FROM restaurant_deposits x
                    LEFT JOIN sales_invoices i ON i.id = x.sales_invoice_id
                    WHERE x.company_id = ? AND x.created_at >= ? AND x.created_at < ?
                      AND COALESCE(i.status, '') <> 'VOID' %1$s
                )
                SELECT day,
                       COUNT(*) FILTER (WHERE kind NOT LIKE 'D!_%%' ESCAPE '!') AS booked,
                       COUNT(*) FILTER (WHERE kind = 'SEATED') AS seated,
                       COUNT(*) FILTER (WHERE kind = 'NO_SHOW') AS no_show,
                       COUNT(*) FILTER (WHERE kind = 'CANCELLED') AS cancelled,
                       SUM(guests) AS guests,
                       COALESCE(SUM(amount) FILTER (WHERE kind = 'D_TAKEN'), 0) AS taken,
                       COALESCE(SUM(amount) FILTER (WHERE kind = 'D_USED'), 0) AS used,
                       COALESCE(SUM(amount) FILTER (WHERE kind = 'D_REFUNDED'), 0) AS refunded,
                       COALESCE(SUM(amount) FILTER (WHERE kind = 'D_KEPT'), 0) AS kept
                FROM e GROUP BY day ORDER BY day
                """.formatted(w.filterSql()),
                (rs, i) -> new RestaurantReservationsReportDto.Row(rs.getString("day"),
                        rs.getLong("booked"), rs.getLong("seated"), rs.getLong("no_show"),
                        rs.getLong("cancelled"), rs.getLong("guests"), rs.getBigDecimal("taken"),
                        rs.getBigDecimal("used"), rs.getBigDecimal("refunded"),
                        rs.getBigDecimal("kept")),
                params.toArray());
        BigDecimal zero = BigDecimal.ZERO;
        var totals = rows.stream().reduce(
                new RestaurantReservationsReportDto.Row("TOTAL", 0, 0, 0, 0, 0, zero, zero, zero, zero),
                (a, b) -> new RestaurantReservationsReportDto.Row("TOTAL", a.booked() + b.booked(),
                        a.seated() + b.seated(), a.noShow() + b.noShow(),
                        a.cancelled() + b.cancelled(), a.guests() + b.guests(),
                        a.depositsTaken().add(b.depositsTaken()),
                        a.depositsUsed().add(b.depositsUsed()),
                        a.depositsRefunded().add(b.depositsRefunded()),
                        a.depositsKept().add(b.depositsKept())));
        return new RestaurantReservationsReportDto(w.header().dto(), from.toString(), to.toString(),
                w.branchName(), w.header().baseCurrency(), rows, totals, Instant.now().toString());
    }
}
