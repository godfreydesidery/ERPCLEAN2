package com.erp.modules.notifications.service.channel;

import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.platform.common.domain.Ulid;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * What each tenant has prepaid for messages through the platform's accounts (ADR-0090). Every
 * change is one statement on the balance, so senders at the same moment cannot spend a message
 * twice. A purchase, a reversal or a correction is also kept as a move; a sent message is counted
 * in the daily usage instead ({@link SendingLimits}).
 */
@Component
public class SendingCredits {

    /** Warn when this share of the last bundle is left. */
    private static final int WARN_AT_ONE_IN = 5;

    private final JdbcTemplate jdbc;

    public SendingCredits(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @param low the balance is at or below the point where the tenant is warned */
    public record Balance(int messages, boolean low) {
    }

    /** Email costs the platform nothing per message, so only the other channels are prepaid. */
    public static boolean prepaid(NotificationChannel channel) {
        return channel != NotificationChannel.EMAIL;
    }

    /** Empty when this tenant never had a balance. */
    public Optional<Balance> balance(Long organisationId, NotificationChannel channel) {
        return jdbc.query("""
                SELECT balance, balance <= warn_at AS low FROM notification_credits
                WHERE organisation_id = ? AND channel = ?
                """, (rs, i) -> new Balance(rs.getInt("balance"), rs.getBoolean("low")),
                organisationId, channel.name()).stream().findFirst();
    }

    /** By organisation id, for the operator's list. */
    public Map<Long, Integer> balances(NotificationChannel channel) {
        Map<Long, Integer> found = new HashMap<>();
        jdbc.query("SELECT organisation_id, balance FROM notification_credits WHERE channel = ?",
                rs -> {
                    found.put(rs.getLong("organisation_id"), rs.getInt("balance"));
                }, channel.name());
        return found;
    }

    /** Takes one message; false when there is none left. */
    boolean take(Long organisationId, NotificationChannel channel) {
        return jdbc.update("""
                UPDATE notification_credits SET balance = balance - 1, updated_at = now()
                WHERE organisation_id = ? AND channel = ? AND balance >= 1
                """, organisationId, channel.name()) == 1;
    }

    /** The provider clearly refused the message. */
    void giveBack(Long organisationId, NotificationChannel channel) {
        jdbc.update("""
                UPDATE notification_credits SET balance = balance + 1, updated_at = now()
                WHERE organisation_id = ? AND channel = ?
                """, organisationId, channel.name());
    }

    /**
     * A payment added its messages, or a cancelled payment takes them back; the balance may then go
     * below zero. Once per payment: a repeated event changes nothing. Call inside a transaction.
     */
    public void applyPayment(Long organisationId, NotificationChannel channel, Long paymentId,
                             int messages, Long actorId) {
        boolean bought = messages > 0;
        int added = jdbc.update("""
                INSERT INTO notification_credit_moves
                    (uid, organisation_id, channel, kind, messages, payment_id, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT ON CONSTRAINT uq_notification_credit_move_payment DO NOTHING
                """, Ulid.next(), organisationId, channel.name(), bought ? "PURCHASE" : "REVERSAL",
                messages, paymentId, actorId);
        if (added == 0) {
            return;
        }
        int warnAt = bought ? messages / WARN_AT_ONE_IN : 0;
        jdbc.update("""
                INSERT INTO notification_credits AS c (organisation_id, channel, balance, warn_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT ON CONSTRAINT uq_notification_credit DO UPDATE
                   SET balance = c.balance + excluded.balance, updated_at = now(),
                       warn_at = CASE WHEN ? THEN excluded.warn_at ELSE c.warn_at END,
                       warned_at = CASE WHEN ? THEN NULL ELSE c.warned_at END
                """, organisationId, channel.name(), messages, warnAt, bought, bought);
    }

    /**
     * The operator's own correction. It cannot take more than there is.
     *
     * @return false when the balance is too small. Call inside a transaction.
     */
    public boolean adjust(Long organisationId, NotificationChannel channel, int messages,
                          String reason, Long actorId) {
        jdbc.update("""
                INSERT INTO notification_credits (organisation_id, channel) VALUES (?, ?)
                ON CONFLICT ON CONSTRAINT uq_notification_credit DO NOTHING
                """, organisationId, channel.name());
        int changed = jdbc.update("""
                UPDATE notification_credits SET balance = balance + ?, updated_at = now(),
                       warned_at = CASE WHEN balance + ? > warn_at THEN NULL ELSE warned_at END
                WHERE organisation_id = ? AND channel = ? AND (? > 0 OR balance + ? >= 0)
                """, messages, messages, organisationId, channel.name(), messages, messages);
        if (changed == 0) {
            return false;
        }
        jdbc.update("""
                INSERT INTO notification_credit_moves
                    (uid, organisation_id, channel, kind, messages, reason, created_by)
                VALUES (?, ?, ?, 'ADJUSTMENT', ?, ?, ?)
                """, Ulid.next(), organisationId, channel.name(), messages, reason, actorId);
        return true;
    }

    /** True once per bundle, for the caller that must send the warning. */
    public boolean warnNow(Long organisationId, NotificationChannel channel) {
        return jdbc.update("""
                UPDATE notification_credits SET warned_at = now()
                WHERE organisation_id = ? AND channel = ? AND balance <= warn_at
                  AND warned_at IS NULL
                """, organisationId, channel.name()) == 1;
    }
}
