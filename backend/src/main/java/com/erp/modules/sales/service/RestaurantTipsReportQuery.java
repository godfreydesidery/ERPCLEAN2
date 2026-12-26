package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.RestaurantTipsReportDto;
import com.erp.modules.sales.domain.dto.RestaurantTipsReportDto.Row;
import com.erp.modules.sales.domain.dto.WaiterSalesRowDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tips per waiter (ADR-0085 A-5): taken and paid out by day, and owed at the end of the last day.
 * Dates, branches and the service charge are those of {@link RestaurantReportQuery}. A voided tip
 * counts nowhere.
 */
@Component
@Transactional(readOnly = true)
public class RestaurantTipsReportQuery {

    private final JdbcTemplate jdbc;
    private final RestaurantReportQuery restaurant;

    public RestaurantTipsReportQuery(JdbcTemplate jdbc, RestaurantReportQuery restaurant) {
        this.jdbc = jdbc;
        this.restaurant = restaurant;
    }

    public RestaurantTipsReportDto tips(Long companyId, LocalDate from, LocalDate to,
                                        String branchUid) {
        var w = restaurant.window(companyId, from, to, null, branchUid, "x.branch_id");
        // Also proves the caller may read the branch, and answers in the same words when not.
        var sales = restaurant.waiterSales(companyId, from, to, null, branchUid);

        List<Object> params = new ArrayList<>(List.of(w.from(), w.from(), w.from(), w.from(),
                companyId, companyId, w.to()));
        params.addAll(w.params());
        Map<String, Row> rows = new LinkedHashMap<>();
        jdbc.query("""
                SELECT u.uid, u.display_name,
                       SUM(CASE WHEN x.at >= ? AND x.kind = 'CASH' THEN x.amount ELSE 0 END) AS cash,
                       SUM(CASE WHEN x.at >= ? AND x.kind = 'MOBILE_MONEY' THEN x.amount ELSE 0 END)
                           AS mobile,
                       SUM(CASE WHEN x.at >= ? AND x.kind = 'CARD' THEN x.amount ELSE 0 END) AS card,
                       SUM(CASE WHEN x.at >= ? AND x.kind = 'PAID' THEN -x.amount ELSE 0 END)
                           AS paid_out,
                       SUM(x.amount) AS unpaid
                FROM (SELECT waiter_id, branch_id, tender_type AS kind, amount, created_at AS at
                      FROM restaurant_tips WHERE company_id = ? AND voided_at IS NULL
                      UNION ALL
                      SELECT tip_waiter_id, branch_id, 'PAID', -amount, created_at
                      FROM pos_session_payouts
                      WHERE company_id = ? AND tip_waiter_id IS NOT NULL) x
                JOIN app_users u ON u.id = x.waiter_id
                WHERE x.at < ?
                """ + w.filterSql() + """

                GROUP BY u.uid, u.display_name
                ORDER BY u.display_name, u.uid
                """, rs -> {
                    BigDecimal cash = rs.getBigDecimal("cash");
                    BigDecimal mobile = rs.getBigDecimal("mobile");
                    BigDecimal card = rs.getBigDecimal("card");
                    rows.put(rs.getString("uid"), new Row(rs.getString("uid"),
                            rs.getString("display_name"), cash, mobile, card,
                            cash.add(mobile).add(card), rs.getBigDecimal("paid_out"),
                            rs.getBigDecimal("unpaid"), BigDecimal.ZERO));
                }, params.toArray());

        for (WaiterSalesRowDto s : sales.rows()) {
            if (s.serviceCharge().signum() != 0) {
                Row r = rows.getOrDefault(s.waiterUid(), empty(s.waiterUid(), s.waiterName()));
                rows.put(s.waiterUid(), new Row(r.waiterUid(), r.waiterName(), r.cash(), r.mobile(),
                        r.card(), r.total(), r.paidOut(), r.unpaid(), s.serviceCharge()));
            }
        }
        List<Row> list = rows.values().stream().filter(RestaurantTipsReportQuery::saysSomething)
                .toList();
        return new RestaurantTipsReportDto(sales.company(), sales.fromDate(), sales.toDate(),
                sales.currency(), list,
                new Row(null, "TOTAL", sum(list, Row::cash), sum(list, Row::mobile),
                        sum(list, Row::card), sum(list, Row::total), sum(list, Row::paidOut),
                        sum(list, Row::unpaid), sum(list, Row::serviceCharge)),
                sales.generatedAt());
    }

    private static Row empty(String uid, String name) {
        BigDecimal zero = BigDecimal.ZERO;
        return new Row(uid, name, zero, zero, zero, zero, zero, zero, zero);
    }

    /** A waiter paid in full before these days, with nothing since, is left out. */
    private static boolean saysSomething(Row r) {
        return r.total().signum() != 0 || r.paidOut().signum() != 0 || r.unpaid().signum() != 0
                || r.serviceCharge().signum() != 0;
    }

    private static BigDecimal sum(List<Row> rows, Function<Row, BigDecimal> of) {
        return rows.stream().map(of).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
