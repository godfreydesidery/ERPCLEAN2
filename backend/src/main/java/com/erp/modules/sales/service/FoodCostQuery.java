package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.FoodCostReportDto;
import com.erp.modules.sales.service.ProfitabilityReportQuery.ProductCost;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Food cost (ADR-0085 B-5): the cost of what the tills sold against its sales. Uses the same figures
 * as the Profitability Report, so a dish costs the same on both. The products a branch sells its
 * service charge and delivery fee as are not food and are left out. Waste and staff meals are read
 * from their stock movements.
 */
@Component
@Transactional(readOnly = true)
public class FoodCostQuery {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final JdbcTemplate             jdbc;
    private final RestaurantReportQuery    reports;
    private final ProfitabilityReportQuery profitability;

    public FoodCostQuery(JdbcTemplate jdbc, RestaurantReportQuery reports,
                         ProfitabilityReportQuery profitability) {
        this.jdbc = jdbc;
        this.reports = reports;
        this.profitability = profitability;
    }

    public FoodCostReportDto foodCost(Long companyId, LocalDate from, LocalDate to,
                                      String branchUid) {
        RestaurantReportQuery.Window w =
                reports.window(companyId, from, to, null, branchUid, "i.branch_id");
        Set<Long> notFood = chargeProducts(companyId);
        List<ProductCost> sold = profitability.tillProductCosts(companyId, w.from(), w.to(),
                        w.filterSql(), w.params()).stream()
                .filter(p -> !notFood.contains(p.productId()))
                .filter(p -> p.net().signum() != 0 || p.quantity().signum() != 0
                        || (p.cost() != null && p.cost().signum() != 0))
                .sorted(Comparator.comparing(ProductCost::net).reversed()
                        .thenComparing(ProductCost::productId))
                .toList();

        Map<Long, String> uids = uids(companyId, sold.stream().map(ProductCost::productId).toList());
        Sum all = new Sum();
        Map<String, Sum> categories = new LinkedHashMap<>();
        List<FoodCostReportDto.Dish> dishes = new ArrayList<>();
        for (ProductCost p : sold) {
            all.add(p);
            categories.computeIfAbsent(p.department(), k -> new Sum()).add(p);
            dishes.add(new FoodCostReportDto.Dish(uids.get(p.productId()), p.name(), p.department(),
                    p.quantity(), p.net(), p.cost(),
                    p.cost() == null ? null : percent(p.cost(), p.net())));
        }
        List<FoodCostReportDto.Category> byCategory = categories.entrySet().stream()
                .map(e -> new FoodCostReportDto.Category(e.getKey(), e.getValue().sales,
                        e.getValue().costOrNull(), e.getValue().percentOfKnown()))
                .sorted(Comparator.comparing(FoodCostReportDto.Category::sales).reversed()
                        .thenComparing(FoodCostReportDto.Category::category))
                .toList();

        Map<String, BigDecimal> lost = lost(companyId, w);
        BigDecimal waste = lost.getOrDefault("WASTE", BigDecimal.ZERO);
        return new FoodCostReportDto(w.header().dto(), from.toString(), to.toString(), branchUid,
                w.header().baseCurrency(), Instant.now().toString(), all.sales, all.costOrNull(),
                all.percentOfKnown(), all.unknown, waste, percent(waste, all.sales),
                lost.getOrDefault("STAFF_MEAL", BigDecimal.ZERO), byCategory, dishes);
    }

    private static final class Sum {
        private BigDecimal sales = BigDecimal.ZERO;
        private BigDecimal unknown = BigDecimal.ZERO;
        private BigDecimal cost = BigDecimal.ZERO;
        private int known;
        private int items;

        void add(ProductCost p) {
            items++;
            sales = sales.add(p.net());
            if (p.cost() == null) {
                unknown = unknown.add(p.net());
            } else {
                known++;
                cost = cost.add(p.cost());
            }
        }

        /** Zero when nothing was sold, null when things were sold and none has a known cost. */
        BigDecimal costOrNull() {
            return known == 0 && items > 0 ? null : cost;
        }

        BigDecimal percentOfKnown() {
            return known == 0 ? null : percent(cost, sales.subtract(unknown));
        }
    }

    private static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        return whole.signum() <= 0 ? null
                : part.multiply(HUNDRED).divide(whole, 2, RoundingMode.HALF_UP);
    }

    private Set<Long> chargeProducts(Long companyId) {
        return new HashSet<>(jdbc.queryForList("""
                SELECT service_charge_product_id FROM restaurant_settings
                 WHERE company_id = ? AND service_charge_product_id IS NOT NULL
                UNION
                SELECT delivery_fee_product_id FROM restaurant_settings
                 WHERE company_id = ? AND delivery_fee_product_id IS NOT NULL
                """, Long.class, companyId, companyId));
    }

    private Map<Long, String> uids(Long companyId, List<Long> ids) {
        Map<Long, String> uids = new HashMap<>();
        if (!ids.isEmpty()) {
            List<Object> params = new ArrayList<>(ids);
            params.add(companyId);
            jdbc.query("SELECT id, uid FROM products WHERE id IN ("
                    + String.join(",", java.util.Collections.nCopies(ids.size(), "?"))
                    + ") AND company_id = ?", rs -> {
                        uids.put(rs.getLong("id"), rs.getString("uid"));
                    }, params.toArray());
        }
        return uids;
    }

    /** Value of waste (written off or cooked and voided) and of staff meals. */
    private Map<String, BigDecimal> lost(Long companyId, RestaurantReportQuery.Window w) {
        List<Object> params = new ArrayList<>(List.of(companyId, w.from(), w.to()));
        params.addAll(w.params());
        Map<String, BigDecimal> lost = new HashMap<>();
        jdbc.query("""
                SELECT i.reason_code,
                       COALESCE(SUM(ABS(i.value_amount) * -SIGN(i.quantity)), 0) AS value
                  FROM stock_movements i
                 WHERE i.company_id = ? AND i.occurred_at >= ? AND i.occurred_at < ?
                   AND i.movement_type = 'ADJUSTMENT' AND i.reason_code IN ('WASTE', 'STAFF_MEAL')
                """ + w.filterSql() + " GROUP BY i.reason_code", rs -> {
                    lost.put(rs.getString("reason_code"), rs.getBigDecimal("value"));
                }, params.toArray());
        return lost;
    }
}
