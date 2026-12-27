package com.erp.modules.notifications.service;

import com.erp.modules.approvals.domain.enums.PendingOperationType;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Names and document numbers for notices, so none shows an internal id or a blank. Cross-module read = scalar native SQL, always company-scoped
 * (module boundary rule; same pattern as {@code ArCustomerNames}).
 */
@Component
public class NotificationNames {

    private final NamedParameterJdbcTemplate jdbc;

    public NotificationNames(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    /** Names of the ACTIVE products among {@code ids}; a product no longer sold is left out. */
    public Map<Long, String> activeProducts(Long companyId, Collection<Long> ids) {
        return names("SELECT id, name FROM products "
                + "WHERE company_id = :companyId AND status = 'ACTIVE' AND id IN (:ids)", companyId, ids);
    }

    public Map<Long, String> customers(Long companyId, Collection<Long> ids) {
        return names("SELECT id, display_name AS name FROM customers "
                + "WHERE company_id = :companyId AND id IN (:ids)", companyId, ids);
    }

    public Map<Long, String> branches(Long companyId, Collection<Long> ids) {
        return names("SELECT id, name FROM branches "
                + "WHERE company_id = :companyId AND id IN (:ids)", companyId, ids);
    }

    /** The goods receipt's number, or null when it has none. */
    public String goodsReceiptNumber(Long companyId, String uid) {
        return one("SELECT receipt_number FROM goods_receipts WHERE company_id = ? AND uid = ?", companyId, uid);
    }

    public String deliveryNumber(Long companyId, String uid) {
        return one("SELECT delivery_number FROM deliveries WHERE company_id = ? AND uid = ?", companyId, uid);
    }

    /** The number of a document sent for approval, or null for a type without one. */
    public String approvalDocumentNumber(Long companyId, String documentType, String uid) {
        if (documentType != null && PendingOperationType.isOne(documentType)) {
            // It has no number until it is posted; the summary says what it is.
            return one("SELECT LEFT(summary, 100) FROM pending_operations WHERE company_id = ? AND uid = ?",
                    companyId, uid);
        }
        String table = switch (documentType == null ? "" : documentType) {
            case "PURCHASE_ORDER" -> "purchase_orders";
            case "SALES_ORDER" -> "sales_orders";
            default -> null;
        };
        return table == null ? null
                : one("SELECT order_number FROM " + table + " WHERE company_id = ? AND uid = ?", companyId, uid);
    }

    public String branch(Long companyId, Long branchId) {
        return branchId == null ? null : branches(companyId, List.of(branchId)).get(branchId);
    }

    public String user(Long userId) {
        return userId == null ? null : first(jdbc.getJdbcTemplate().queryForList(
                "SELECT display_name FROM app_users WHERE id = ?", String.class, userId));
    }

    private String one(String sql, Long companyId, String uid) {
        return first(jdbc.getJdbcTemplate().queryForList(sql, String.class, companyId, uid));
    }

    private static String first(List<String> rows) {
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Map<Long, String> names(String sql, Long companyId, Collection<Long> ids) {
        Map<Long, String> out = new HashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        jdbc.query(sql, new MapSqlParameterSource("companyId", companyId).addValue("ids", ids),
                rs -> {
                    out.put(rs.getLong("id"), rs.getString("name"));
                });
        return out;
    }
}
