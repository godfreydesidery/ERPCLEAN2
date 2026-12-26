package com.erp.modules.notifications.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Names for the scanner's notices. Cross-module read = scalar native SQL, always company-scoped
 * (module boundary rule; same pattern as {@code ArCustomerNames}).
 */
@Component
public class NotificationScanNames {

    private final NamedParameterJdbcTemplate jdbc;

    public NotificationScanNames(JdbcTemplate jdbc) {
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
