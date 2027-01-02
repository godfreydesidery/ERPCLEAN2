package com.erp.modules.notifications.service;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Till shifts still open since before a given moment (ADR-0091). Native SQL: another module's rows,
 * always company-scoped (the module boundary rule, as in {@link NotificationNames}).
 */
@Component
public class ShiftLeftOpenQuery {

    public record Shift(String uid, Long branchId, String sessionNumber, String tillName,
                        String cashierName, Instant openedAt) {
    }

    private final JdbcTemplate jdbc;

    public ShiftLeftOpenQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Oldest first. */
    public List<Shift> openSinceBefore(Long companyId, Instant cutoff) {
        return jdbc.query("""
                SELECT s.uid, s.branch_id, s.session_number, t.name, u.display_name, s.opened_at
                  FROM pos_sessions s
                  LEFT JOIN pos_tills t ON t.id = s.pos_till_id AND t.company_id = s.company_id
                  LEFT JOIN app_users u ON u.id = s.cashier_id
                 WHERE s.company_id = ? AND s.status = 'OPEN' AND s.opened_at < ?
                 ORDER BY s.opened_at, s.id
                """,
                (rs, n) -> new Shift(rs.getString(1), rs.getLong(2), rs.getString(3),
                        rs.getString(4), rs.getString(5),
                        rs.getObject(6, OffsetDateTime.class).toInstant()),
                companyId, cutoff.atOffset(ZoneOffset.UTC));
    }
}
