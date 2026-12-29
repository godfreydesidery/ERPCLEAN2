package com.erp.modules.notifications.service;

import com.erp.modules.notifications.domain.dto.BillingEmailDto;
import com.erp.modules.notifications.domain.entity.SubscriptionBillingEmail;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A tenant's latest invoice and payment emails, for the platform operator (ADR-0089). */
@Service
@Transactional(readOnly = true)
public class BillingEmailQuery {

    /** Sending takes seconds. One still waiting after this was cut off by a restart. */
    static final Duration STALE = Duration.ofMinutes(10);
    private static final int LATEST = 50;

    private final JdbcTemplate jdbc;

    public BillingEmailQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<BillingEmailDto> forOrganisation(String organisationUid) {
        RequestContext.Principal caller = RequestContext.get();
        if (caller == null || !caller.root()) {
            throw new NotFoundException("Not found.");
        }
        Instant stale = Instant.now().minus(STALE);
        return jdbc.query("""
                SELECT e.uid, e.kind, i.invoice_no, e.sent_to, e.status, e.problem, e.created_at,
                       u.username
                FROM subscription_billing_emails e
                JOIN organisations o ON o.id = e.organisation_id
                LEFT JOIN subscription_invoices i ON i.id = e.invoice_id
                LEFT JOIN app_users u ON u.id = e.created_by
                WHERE o.uid = ?
                ORDER BY e.created_at DESC, e.id DESC
                LIMIT ?
                """, (rs, n) -> {
            Instant at = rs.getTimestamp("created_at").toInstant();
            boolean cutOff = SubscriptionBillingEmail.PENDING.equals(rs.getString("status"))
                    && at.isBefore(stale);
            return new BillingEmailDto(rs.getString("uid"), rs.getString("kind"),
                    rs.getString("invoice_no"), rs.getString("sent_to"),
                    cutOff ? SubscriptionBillingEmail.UNKNOWN : rs.getString("status"),
                    cutOff ? "The server stopped before this was confirmed, so it may or may not "
                            + "have been sent." : rs.getString("problem"),
                    at, rs.getString("username"));
        }, organisationUid, LATEST);
    }
}
