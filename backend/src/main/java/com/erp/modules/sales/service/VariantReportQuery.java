package com.erp.modules.sales.service;

import com.erp.modules.products.domain.dto.VariantAttributeDto;
import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.sales.domain.dto.VariantReportDto;
import com.erp.modules.sales.domain.dto.VariantReportGroupDto;
import com.erp.modules.sales.domain.dto.VariantReportRowDto;
import com.erp.modules.sales.domain.dto.VariantReportValueOptionDto;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.BranchReadScope;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock and Sales by Variant (#489, ADR-0079): every variant group with its total and the split per
 * variant, optionally only the variants carrying one attribute value (all "64GB", all "Black").
 *
 * <p><b>Same sales figures as the Sales Report.</b> The rules of {@link SalesReportQuery} apply
 * unchanged: FINALISED invoices only, windowed on {@code finalised_at} in the company's time zone;
 * till returns come off in the window the return was made ({@link PosReturnSql}); money is VAT
 * inclusive and converted to the base currency line by line ({@link BaseCurrencySql}). A variant
 * therefore shows exactly the quantity and amount of its own Sales Report row, which
 * {@code VariantReportQueryIT} proves by comparing the two.
 *
 * <p><b>On hand</b> is the same present-moment sum of {@code stock_on_hand} as the Sales Report's
 * stock column, for the branches the caller may read.
 *
 * <p><b>Units.</b> Every quantity is in the product's base unit. Variants of one group may be kept in
 * different base units (existing products can be linked), and then the group has no quantity totals:
 * pieces and boxes are never added together.
 *
 * <p><b>Withheld figures are not read.</b> Stock and sales have separate permissions. The query for
 * a side the caller may not see is not run, and the response says so.
 *
 * <p>Products, groups and stock belong to other modules; they are read as company-scoped scalar SQL.
 */
@Component
@Transactional(readOnly = true)
public class VariantReportQuery {

    private static final String DEFAULT_TIME_ZONE = "Africa/Dar_es_Salaam";
    private static final String ACTIVE = "ACTIVE";

    /** Attribute by attribute in the group's order (64GB before 128GB), then by code. */
    private static final Comparator<Variant> VARIANT_ORDER = (a, b) -> {
        int shared = Math.min(a.attributes().size(), b.attributes().size());
        for (int i = 0; i < shared; i++) {
            VariantAttributeDto x = a.attributes().get(i);
            VariantAttributeDto y = b.attributes().get(i);
            int c = Integer.compare(x.sortOrder(), y.sortOrder());
            if (c == 0) {
                c = x.value().compareToIgnoreCase(y.value());
            }
            if (c != 0) {
                return c;
            }
        }
        return a.code().compareTo(b.code());
    };

    private final JdbcTemplate    jdbc;
    private final ScopeGuard      scopeGuard;
    private final BranchReadGuard branchGuard;

    public VariantReportQuery(JdbcTemplate jdbc, ScopeGuard scopeGuard,
                              BranchReadGuard branchGuard) {
        this.jdbc        = jdbc;
        this.scopeGuard  = scopeGuard;
        this.branchGuard = branchGuard;
    }

    /**
     * @param fromDate          first day of sales; ignored when {@code includeSales} is false
     * @param toDate            last day of sales, inclusive; ignored when {@code includeSales} is false
     * @param branchUid         optional; null covers every branch the caller may read
     * @param groupSearch       optional; part of the group's name
     * @param attributeValueUid optional; keeps only variants carrying this value
     * @param includeStock      whether the caller may see stock
     * @param includeSales      whether the caller may see sales
     */
    public VariantReportDto report(Long companyId, LocalDate fromDate, LocalDate toDate,
                                   String branchUid, String groupSearch, String attributeValueUid,
                                   boolean includeStock, boolean includeSales) {
        RequestContext.Principal principal = RequestContext.get();
        scopeGuard.assertCanActIn(principal, companyId);

        if (includeSales) {
            if (fromDate == null || toDate == null) {
                throw new IllegalArgumentException("Choose the dates this report should cover.");
            }
            if (toDate.isBefore(fromDate)) {
                throw new IllegalArgumentException("The end date cannot be before the start date.");
            }
        }

        CompanyHeader header = loadCompanyHeader(companyId);
        Long branchId = resolveBranch(branchUid, companyId);
        BranchReadScope scope = branchGuard.readScope(principal, companyId, branchId);
        AttributeValue value = resolveValue(attributeValueUid, companyId);
        String search = groupSearch == null || groupSearch.isBlank() ? null : groupSearch.trim();

        List<Variant> variants = loadVariants(companyId, search, value);
        Map<Long, BigDecimal> stock = includeStock ? loadStock(companyId, scope) : Map.of();
        Map<Long, Sold> sales = includeSales
                ? loadSales(companyId, fromDate, toDate, header.zone(), scope) : Map.of();

        List<VariantReportGroupDto> groups = toGroups(variants, stock, sales, includeStock,
                includeSales);

        return new VariantReportDto(
                header.dto(),
                includeSales ? fromDate.toString() : null,
                includeSales ? toDate.toString() : null,
                scope.label(),
                search,
                value != null ? value.attributeName() + ": " + value.value() : null,
                header.baseCurrency(),
                includeStock,
                includeSales,
                groups,
                groups.stream().mapToInt(g -> g.variants().size()).sum(),
                includeSales ? sum(groups, VariantReportGroupDto::salesAmount) : null,
                loadValueOptions(companyId),
                Instant.now().toString());
    }

    // -------------------------------------------------------------------------

    private static List<VariantReportGroupDto> toGroups(List<Variant> variants,
                                                        Map<Long, BigDecimal> stock,
                                                        Map<Long, Sold> sales,
                                                        boolean includeStock,
                                                        boolean includeSales) {
        Map<String, List<Variant>> byGroup = new LinkedHashMap<>();
        for (Variant v : variants) {
            // A discontinued item stays only while there is something to report about it, so its
            // past sales are never lost from the totals.
            boolean hasFigures = stock.getOrDefault(v.productId(), BigDecimal.ZERO).signum() != 0
                    || sales.containsKey(v.productId());
            if (v.active() || hasFigures) {
                byGroup.computeIfAbsent(v.groupUid(), k -> new ArrayList<>()).add(v);
            }
        }

        List<VariantReportGroupDto> groups = new ArrayList<>(byGroup.size());
        for (List<Variant> members : byGroup.values()) {
            members.sort(VARIANT_ORDER);
            List<VariantReportRowDto> rows = new ArrayList<>(members.size());
            for (Variant v : members) {
                Sold sold = sales.getOrDefault(v.productId(), Sold.NOTHING);
                rows.add(new VariantReportRowDto(v.productUid(), v.code(), v.name(),
                        v.attributes(), v.baseUnit(),
                        includeStock ? stock.getOrDefault(v.productId(), BigDecimal.ZERO) : null,
                        includeSales ? sold.qty() : null,
                        includeSales ? sold.amount() : null));
            }
            Variant first = members.get(0);
            boolean mixed = members.stream().map(Variant::baseUnitId).distinct().count() > 1;
            groups.add(new VariantReportGroupDto(first.groupUid(), first.groupName(),
                    mixed ? null : first.baseUnit(), mixed,
                    includeStock && !mixed ? sum(rows, VariantReportRowDto::onHand) : null,
                    includeSales && !mixed ? sum(rows, VariantReportRowDto::qtySold) : null,
                    includeSales ? sum(rows, VariantReportRowDto::salesAmount) : null,
                    rows));
        }
        return groups;
    }

    private static <T> BigDecimal sum(List<T> items, Function<T, BigDecimal> figure) {
        return items.stream().map(figure).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** The variants that match the filters, group by group, each with its attribute values. */
    private List<Variant> loadVariants(Long companyId, String search, AttributeValue value) {
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        StringBuilder filter = new StringBuilder();
        if (search != null) {
            filter.append(" AND g.name ILIKE ? ESCAPE '\\'");
            params.add("%" + escapeLike(search) + "%");
        }
        if (value != null) {
            filter.append(" AND EXISTS (SELECT 1 FROM product_variant_values f")
                    .append(" WHERE f.product_id = pv.product_id AND f.attribute_value_id = ?)");
            params.add(value.id());
        }
        Map<Long, Variant> byProduct = new LinkedHashMap<>();
        jdbc.query(
                """
                SELECT p.id AS product_id, p.uid AS product_uid, p.code AS product_code,
                       p.name AS product_name, p.status AS product_status,
                       p.base_unit_id AS base_unit_id,
                       COALESCE(NULLIF(TRIM(u.symbol), ''), u.code) AS base_unit,
                       g.uid AS group_uid, g.name AS group_name, g.status AS group_status,
                       a.uid AS attribute_uid, a.name AS attribute_name,
                       v.uid AS value_uid, v.value AS value, v.sort_order AS sort_order
                FROM product_variants pv
                JOIN products p               ON p.id = pv.product_id AND p.company_id = pv.company_id
                JOIN product_variant_groups g ON g.id = pv.group_id   AND g.company_id = pv.company_id
                LEFT JOIN units_of_measure u  ON u.id = p.base_unit_id
                LEFT JOIN product_variant_values pvv ON pvv.product_id = pv.product_id
                LEFT JOIN product_attribute_values v ON v.id = pvv.attribute_value_id
                LEFT JOIN product_attributes a       ON a.id = pvv.attribute_id
                LEFT JOIN product_variant_group_attributes ga
                       ON ga.group_id = pv.group_id AND ga.attribute_id = pvv.attribute_id
                WHERE pv.company_id = ?
                """ + filter + """

                ORDER BY lower(g.name), g.id, p.id, ga.position NULLS LAST, a.name
                """,
                rs -> {
                    Variant variant = byProduct.get(rs.getLong("product_id"));
                    if (variant == null) {
                        variant = new Variant(
                                rs.getLong("product_id"),
                                rs.getString("product_uid"),
                                rs.getString("product_code"),
                                rs.getString("product_name"),
                                ACTIVE.equals(rs.getString("product_status"))
                                        && ACTIVE.equals(rs.getString("group_status")),
                                rs.getLong("base_unit_id"),
                                rs.getString("base_unit"),
                                rs.getString("group_uid"),
                                rs.getString("group_name"),
                                new ArrayList<>());
                        byProduct.put(variant.productId(), variant);
                    }
                    if (rs.getString("value_uid") != null) {
                        variant.attributes().add(new VariantAttributeDto(
                                rs.getString("attribute_uid"),
                                rs.getString("attribute_name"),
                                rs.getString("value_uid"),
                                rs.getString("value"),
                                rs.getInt("sort_order")));
                    }
                },
                params.toArray());
        return new ArrayList<>(byProduct.values());
    }

    private Map<Long, BigDecimal> loadStock(Long companyId, BranchReadScope scope) {
        Map<Long, BigDecimal> result = new HashMap<>();
        jdbc.query(
                """
                SELECT soh.product_id AS product_id, SUM(soh.quantity) AS qty
                FROM stock_on_hand soh
                JOIN product_variants pv ON pv.product_id = soh.product_id
                WHERE soh.company_id = ?
                """ + scope.sql("soh.branch_id") + """

                GROUP BY soh.product_id
                """,
                rs -> {
                    result.put(rs.getLong("product_id"), rs.getBigDecimal("qty"));
                },
                companyId);
        return result;
    }

    /**
     * Net sales per variant. The two halves and their conditions are those of the Sales Report's
     * register: sold lines, then till returns as negatives. A change there must be made here too;
     * {@code VariantReportQueryIT} fails if the two drift apart.
     */
    private Map<Long, Sold> loadSales(Long companyId, LocalDate fromDate, LocalDate toDate,
                                      ZoneId zone, BranchReadScope scope) {
        OffsetDateTime from = fromDate.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime to   = toDate.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        int baseScale = BaseCurrencySql.baseScale(jdbc, companyId);
        String branchSql = scope.sql("i.branch_id");

        String sql = "SELECT t.product_id AS product_id, SUM(t.qty) AS qty, SUM(t.gross) AS amount\n"
                + "FROM (\n"
                + "    SELECT l.product_id AS product_id, l.qty_in_base AS qty,\n"
                + "           " + BaseCurrencySql.grossToBase("l.net_amount", "l.vat_amount",
                        "i.fx_rate", baseScale) + " AS gross\n"
                + """
                    FROM sales_invoice_lines l
                    JOIN sales_invoices i    ON i.id = l.invoice_id
                    JOIN product_variants pv ON pv.product_id = l.product_id
                    WHERE i.company_id = ?
                      AND i.status = 'FINALISED'
                      AND i.finalised_at >= ?
                      AND i.finalised_at <  ?
                """ + branchSql + """

                    UNION ALL
                    SELECT l.product_id, -rl.qty_returned_base,
                """
                + "           -" + PosReturnSql.gross(baseScale) + "\n"
                + PosReturnSql.RETURNED_FROM
                + """
                    JOIN product_variants pv ON pv.product_id = l.product_id
                    WHERE rt.company_id = ?
                      AND rt.created_at >= ?
                      AND rt.created_at <  ?
                """ + branchSql + """

                ) t
                GROUP BY t.product_id
                """;

        Map<Long, Sold> result = new HashMap<>();
        jdbc.query(sql,
                rs -> {
                    result.put(rs.getLong("product_id"),
                            new Sold(rs.getBigDecimal("qty"), rs.getBigDecimal("amount")));
                },
                companyId, from, to, companyId, from, to);
        return result;
    }

    /** Attribute values carried by at least one variant of the company, in display order. */
    private List<VariantReportValueOptionDto> loadValueOptions(Long companyId) {
        return jdbc.query(
                """
                SELECT v.uid AS value_uid, a.name AS attribute_name, v.value AS value
                FROM product_attribute_values v
                JOIN product_attributes a ON a.id = v.attribute_id
                WHERE v.company_id = ?
                  AND EXISTS (SELECT 1 FROM product_variant_values pvv
                              WHERE pvv.attribute_value_id = v.id)
                ORDER BY lower(a.name), v.sort_order, lower(v.value)
                """,
                (rs, rowNum) -> new VariantReportValueOptionDto(rs.getString("value_uid"),
                        rs.getString("attribute_name"), rs.getString("value")),
                companyId);
    }

    private AttributeValue resolveValue(String uid, Long companyId) {
        if (uid == null || uid.isBlank()) {
            return null;
        }
        List<AttributeValue> found = jdbc.query(
                """
                SELECT v.id AS id, a.name AS attribute_name, v.value AS value
                FROM product_attribute_values v
                JOIN product_attributes a ON a.id = v.attribute_id
                WHERE v.uid = ? AND v.company_id = ?
                """,
                (rs, rowNum) -> new AttributeValue(rs.getLong("id"),
                        rs.getString("attribute_name"), rs.getString("value")),
                uid.trim(), companyId);
        if (found.isEmpty()) {
            throw NotFoundException.of("Attribute value", uid);
        }
        return found.get(0);
    }

    private Long resolveBranch(String uid, Long companyId) {
        if (uid == null || uid.isBlank()) {
            return null;
        }
        List<Long> found = jdbc.query("SELECT id FROM branches WHERE uid = ? AND company_id = ?",
                (rs, rowNum) -> rs.getLong("id"), uid.trim(), companyId);
        if (found.isEmpty()) {
            throw NotFoundException.of("Branch", uid);
        }
        return found.get(0);
    }

    private CompanyHeader loadCompanyHeader(Long companyId) {
        List<CompanyHeader> found = jdbc.query(
                """
                SELECT name, legal_name, tax_id, vrn, contact_phone, contact_email,
                       address_line1, address_line2, city, region, country, time_zone, base_currency
                FROM companies
                WHERE id = ?
                """,
                (rs, rowNum) -> new CompanyHeader(
                        new ReportCompanyHeaderDto(
                                rs.getString("name"),
                                rs.getString("legal_name"),
                                rs.getString("address_line1"),
                                rs.getString("address_line2"),
                                rs.getString("city"),
                                rs.getString("region"),
                                rs.getString("country"),
                                rs.getString("contact_phone"),
                                rs.getString("contact_email"),
                                rs.getString("tax_id"),
                                rs.getString("vrn")),
                        rs.getString("time_zone"),
                        rs.getString("base_currency")),
                companyId);
        if (found.isEmpty()) {
            throw new NotFoundException("Company not found.");
        }
        return found.get(0);
    }

    /** Typed % and _ are searched for as themselves, not as wildcards. */
    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private record Variant(Long productId, String productUid, String code, String name,
                           boolean active, Long baseUnitId, String baseUnit, String groupUid,
                           String groupName, List<VariantAttributeDto> attributes) {}

    private record Sold(BigDecimal qty, BigDecimal amount) {
        static final Sold NOTHING = new Sold(BigDecimal.ZERO, BigDecimal.ZERO);
    }

    private record AttributeValue(Long id, String attributeName, String value) {}

    private record CompanyHeader(ReportCompanyHeaderDto dto, String timeZone, String baseCurrency) {
        ZoneId zone() {
            return ZoneId.of(timeZone != null ? timeZone : DEFAULT_TIME_ZONE);
        }
    }
}
