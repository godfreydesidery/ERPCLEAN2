package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.ChangedPricesDto;
import com.erp.modules.products.domain.dto.SellingPriceQuery;
import com.erp.modules.products.domain.dto.UnitPriceQuoteDto;
import com.erp.modules.products.domain.enums.PriceSource;
import com.erp.modules.products.repository.ProductBranchRepository;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which products need a new shelf label (#493): those whose walk-in price at the caller's branch
 * changed on or after a date.
 *
 * <p>Two steps. The database names the products something happened to; then the price resolver the
 * till uses says what prices each one today, and only a change to THAT price counts. So a wholesale
 * price change, or a company price change on an item this branch prices itself, is not listed.
 *
 * <p>Where the facts come from:
 * <ul>
 *   <li>list price — {@code product_prices.updated_at}. It covers single edits, imports and mass
 *       changes alike; the audit trail does not name the products of a mass change;</li>
 *   <li>branch price (ADR-0073) — the audit trail, because {@code product_branch} has no change
 *       date;</li>
 *   <li>price removed, default list switched, list archived or restored — the audit trail;</li>
 *   <li>a price or list that started or ended by date — its own dates.</li>
 * </ul>
 *
 * <p>Not detected: a changed VAT rate, and edits on the price list form itself (VAT included,
 * dates cleared, default ticked there), whose audit rows do not say what changed.
 */
@Service
@Transactional(readOnly = true)
public class ChangedPriceQuery {

    static final int MAX_PRODUCTS = 500;

    /** Only what a shelf can carry: active, for sale, after the caller's cursor. */
    private static final String PRODUCT = """
             JOIN products p ON p.id = %s AND p.company_id = :company
                            AND p.status = 'ACTIVE' AND p.sellable AND p.id > :after
            """;

    /** Base-unit rows, including one keyed on the base unit itself, which the resolver accepts. */
    private static final String BASE_ROWS = """
            SELECT p.id, p.base_unit_id, pl.uid AS list_uid
            FROM product_prices pp
            JOIN price_lists pl ON pl.id = pp.price_list_id
            """ + PRODUCT.formatted("pp.product_id") + """
            WHERE pp.company_id = :company AND (pp.unit_id IS NULL OR pp.unit_id = p.base_unit_id)
            """;

    private static final String TOUCHED = BASE_ROWS
            + " AND COALESCE(pp.updated_at, pp.created_at) >= :since";

    /** A list made the default, or restored, now prices items another list priced before. */
    private static final String LIST_TOOK_OVER = BASE_ROWS + """
             AND EXISTS (SELECT 1 FROM audit_logs a WHERE a.target_type = 'price_lists'
                         AND a.target_id = pl.id AND a.at >= :since
                         AND a.action IN ('PRICELIST.SET_DEFAULT', 'PRICELIST.RESTORE'))
             AND EXISTS (SELECT 1 FROM product_prices o WHERE o.product_id = pp.product_id
                         AND o.price_list_id <> pp.price_list_id)
            """;

    private static final String LIST_ARCHIVED = BASE_ROWS + """
             AND EXISTS (SELECT 1 FROM audit_logs a WHERE a.target_type = 'price_lists'
                         AND a.target_id = pl.id AND a.at >= :since
                         AND a.action = 'PRICELIST.ARCHIVE')
            """;

    private static final String STARTED_OR_ENDED = BASE_ROWS + """
             AND (pp.effective_from BETWEEN :sinceDate AND :today
                  OR pl.effective_from BETWEEN :sinceDate AND :today
                  OR pp.effective_to BETWEEN :dayBefore AND :yesterday
                  OR pl.effective_to BETWEEN :dayBefore AND :yesterday)
            """;

    private static final String PRICE_REMOVED = """
            SELECT p.id, p.base_unit_id, a.detail->>'priceListUid' AS list_uid
            FROM audit_logs a
            """ + PRODUCT.formatted("a.target_id") + """
            WHERE a.action = 'PRODUCT.PRICE.REMOVE' AND a.at >= :since
              AND COALESCE(a.detail->>'unit', 'BASE') = 'BASE'
            """;

    /** The branch price in force before and after each edit; a switched-off row prices nothing. */
    private static final String BRANCH_PRICE = """
            SELECT p.id, p.base_unit_id, CAST(NULL AS VARCHAR) AS list_uid
            FROM audit_logs a
            JOIN branches b ON b.id = :branch AND b.uid = a.detail->>'branchUid'
            """ + PRODUCT.formatted("a.target_id") + """
            WHERE a.at >= :since AND a.target_type = 'products'
              AND (a.action = 'PRODUCT.BRANCH.ADD'
                   OR (a.action = 'PRODUCT.UPDATE'
                       AND a.detail->>'action' IN ('BRANCH_OVERRIDES', 'BRANCH_MENU')))
              AND CASE WHEN COALESCE(a.detail->>'soldHere', a.detail->>'active', 'true') = 'true'
                       THEN CAST(NULLIF(a.detail->>'branchPrice', 'null') AS NUMERIC) END
                  IS DISTINCT FROM
                  CASE WHEN COALESCE(a.detail->>'previousSoldHere', a.detail->>'previousActive',
                                     'true') = 'true'
                       THEN CAST(NULLIF(a.detail->>'previousBranchPrice', 'null') AS NUMERIC) END
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final PriceResolutionService prices;
    private final ProductBranchRepository productBranches;
    private final CompanyCalendar calendar;
    private final ScopeGuard scopeGuard;

    public ChangedPriceQuery(NamedParameterJdbcTemplate jdbc, PriceResolutionService prices,
                             ProductBranchRepository productBranches, CompanyCalendar calendar,
                             ScopeGuard scopeGuard) {
        this.jdbc = jdbc;
        this.prices = prices;
        this.productBranches = productBranches;
        this.calendar = calendar;
        this.scopeGuard = scopeGuard;
    }

    /**
     * @param since   first day to look at, in the company's own time zone
     * @param afterId continue after this product id; null starts from the beginning
     * @param limit   products wanted, 1 to {@value #MAX_PRODUCTS}
     */
    public ChangedPricesDto changedSince(Long companyId, LocalDate since, Long afterId, int limit) {
        RequestContext.Principal who = RequestContext.get();
        scopeGuard.assertCanActIn(who, companyId);
        // The price depends on the active branch, so that branch must be this company's.
        if (who == null || !companyId.equals(who.companyId())) {
            throw new IllegalArgumentException("Switch to a branch of that company to print its labels.");
        }
        LocalDate today = calendar.today(companyId);
        if (since.isAfter(today)) {
            throw new IllegalArgumentException("Choose today or an earlier date.");
        }
        int wanted = Math.max(1, Math.min(limit, MAX_PRODUCTS));
        Long branchId = who.branchId();
        LocalDate dayBefore = since.minusDays(1);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("company", companyId)
                .addValue("after", afterId == null ? 0L : afterId)
                .addValue("since", Timestamp.from(calendar.startOfDay(companyId, since)))
                .addValue("sinceDate", since)
                .addValue("today", today)
                .addValue("dayBefore", dayBefore)
                .addValue("yesterday", today.minusDays(1));

        // Product id -> base unit id, in id order: every product something happened to.
        TreeMap<Long, Long> candidates = new TreeMap<>();
        Map<Long, Set<String>> newOnList = read(TOUCHED, params, candidates);
        read(LIST_TOOK_OVER, params, candidates)
                .forEach((id, lists) -> newOnList.computeIfAbsent(id, k -> new HashSet<>()).addAll(lists));
        Set<Long> lostAPrice = new HashSet<>(read(LIST_ARCHIVED, params, candidates).keySet());
        lostAPrice.addAll(read(PRICE_REMOVED, params, candidates).keySet());
        Set<Long> byDate = read(STARTED_OR_ENDED, params, candidates).keySet();
        Set<Long> branchPriced = branchId == null ? Set.of()
                : read(BRANCH_PRICE, params.addValue("branch", branchId), candidates).keySet();
        Set<String> defaultLists = new HashSet<>(jdbc.queryForList(
                "SELECT uid FROM price_lists WHERE company_id = :company AND is_default",
                params, String.class));

        List<Long> found = new ArrayList<>();
        for (Map.Entry<Long, Long> candidate : candidates.entrySet()) {
            Long id = candidate.getKey();
            UnitPriceQuoteDto now = quote(companyId, id, candidate.getValue(), today, branchId);
            if (now == null) {
                continue;   // no price to print
            }
            boolean changed = branchPriced.contains(id)
                    || (now.source() != PriceSource.BRANCH_PRICE
                        && (newOnList.getOrDefault(id, Set.of()).contains(now.priceListUid())
                            || (lostAPrice.contains(id) && !defaultLists.contains(now.priceListUid()))))
                    || (byDate.contains(id) && differs(now,
                            quote(companyId, id, candidate.getValue(), dayBefore, branchId)));
            if (!changed || (branchId != null
                    && !productBranches.isSoldAt(id, branchId).orElse(true))) {
                continue;
            }
            if (found.size() == wanted) {
                return new ChangedPricesDto(found, found.get(wanted - 1));
            }
            found.add(id);
        }
        return new ChangedPricesDto(found, null);
    }

    /** Runs one candidate query: adds its products to {@code candidates}, returns their lists. */
    private Map<Long, Set<String>> read(String sql, MapSqlParameterSource params,
                                        Map<Long, Long> candidates) {
        Map<Long, Set<String>> lists = new HashMap<>();
        jdbc.query(sql, params, rs -> {
            long id = rs.getLong("id");
            candidates.put(id, rs.getLong("base_unit_id"));
            lists.computeIfAbsent(id, k -> new HashSet<>()).add(rs.getString("list_uid"));
        });
        return lists;
    }

    /** The walk-in price of one base unit at the branch — the question the label and the till ask. */
    private UnitPriceQuoteDto quote(Long companyId, Long productId, Long baseUnitId, LocalDate on,
                                    Long branchId) {
        return prices.findSellingPriceQuote(new SellingPriceQuery(companyId, productId, baseUnitId,
                null, null, null, null, on, branchId)).price();
    }

    private static boolean differs(UnitPriceQuoteDto now, UnitPriceQuoteDto before) {
        return before == null || now.amount().compareTo(before.amount()) != 0
                || now.vatInclusive() != before.vatInclusive()
                || !now.currency().equals(before.currency());
    }
}
