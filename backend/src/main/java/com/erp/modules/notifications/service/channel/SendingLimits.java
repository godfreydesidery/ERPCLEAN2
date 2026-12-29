package com.erp.modules.notifications.service.channel;

import com.erp.modules.notifications.domain.entity.NotificationChannelSetting;
import com.erp.modules.notifications.domain.entity.NotificationPlatformLimit;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.domain.enums.SuppressionReason;
import com.erp.modules.notifications.repository.NotificationChannelSettingRepository;
import com.erp.modules.notifications.repository.NotificationPlatformLimitRepository;
import com.erp.platform.common.time.BusinessZone;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The platform operator's stop switches and daily limits, and the count of what each tenant sends
 * (V149). Asked just before each message, so a stop also holds back messages already waiting.
 *
 * <p>The switch for the whole platform stops everything, tenants' own accounts included. A tenant's
 * switch and limit cover only what it sends through the platform's accounts. A day runs from
 * midnight to midnight in {@link BusinessZone#DEFAULT}, the same for every tenant.
 */
@Component
public class SendingLimits {

    /** Messages per tenant and day while the operator has not set another default. */
    public static final int BUILT_IN_DAILY_LIMIT = 200;

    private final NotificationPlatformLimitRepository limits;
    private final NotificationChannelSettingRepository channels;
    private final JdbcTemplate jdbc;
    private final SendingCredits credits;
    private final TransactionTemplate tx;

    public SendingLimits(NotificationPlatformLimitRepository limits,
                         NotificationChannelSettingRepository channels, JdbcTemplate jdbc,
                         SendingCredits credits, PlatformTransactionManager transactions) {
        this.limits = limits;
        this.channels = channels;
        this.jdbc = jdbc;
        this.credits = credits;
        this.tx = new TransactionTemplate(transactions);
    }

    /** @param blocked why the message must not be sent, or null when it may */
    public record Permit(Long organisationId, NotificationChannel channel, boolean platformAccount,
                         LocalDate day, SuppressionReason blocked) {
    }

    public static LocalDate today() {
        return BusinessZone.dateOf(Instant.now(), BusinessZone.DEFAULT);
    }

    /** The operator stopped the channel for everyone. */
    public boolean stoppedForAll(NotificationChannel channel) {
        return limits.findByOrganisationIdIsNullAndChannel(channel)
                .map(NotificationPlatformLimit::isStopped).orElse(false);
    }

    /** This tenant may not use the platform's accounts now. */
    public boolean platformStoppedFor(Long organisationId, NotificationChannel channel) {
        return stoppedForAll(channel)
                || limits.findByOrganisationIdAndChannel(organisationId, channel)
                        .map(NotificationPlatformLimit::isStopped).orElse(false);
    }

    /**
     * Takes one place in the tenant's day and, for a prepaid channel, one message from its balance
     * (both or neither), or says why it cannot. Call outside a transaction.
     */
    public Permit take(Long organisationId, NotificationChannel channel, boolean platformAccount) {
        LocalDate day = today();
        boolean stopped = platformAccount ? platformStoppedFor(organisationId, channel)
                : stoppedForAll(channel);
        SuppressionReason blocked = stopped ? SuppressionReason.PLATFORM_STOPPED : null;
        if (blocked == null) {
            blocked = tx.execute(status -> {
                SuppressionReason no = place(organisationId, channel, platformAccount, day);
                if (no == null && platformAccount && SendingCredits.prepaid(channel)
                        && !credits.take(organisationId, channel)) {
                    status.setRollbackOnly();   // the place in the day is not used either
                    return SuppressionReason.NO_CREDIT;
                }
                return no;
            });
        }
        if (blocked != null) {
            jdbc.update("""
                    INSERT INTO notification_daily_usage AS u
                        (organisation_id, channel, usage_date, account_owner, held_back)
                    VALUES (?, ?, ?, ?, 1)
                    ON CONFLICT ON CONSTRAINT uq_notification_daily_usage
                    DO UPDATE SET held_back = u.held_back + 1
                    """, organisationId, channel.name(), day, owner(platformAccount));
        }
        return new Permit(organisationId, channel, platformAccount, day, blocked);
    }

    private SuppressionReason place(Long organisationId, NotificationChannel channel,
                                    boolean platformAccount, LocalDate day) {
        int limit = platformAccount ? dailyLimit(organisationId, channel)
                : ownDailyLimit(organisationId, channel).orElse(Integer.MAX_VALUE);
        // One statement, so two messages at the same moment cannot both take the last place.
        int taken = jdbc.update("""
                INSERT INTO notification_daily_usage AS u
                    (organisation_id, channel, usage_date, account_owner, used)
                VALUES (?, ?, ?, ?, 1)
                ON CONFLICT ON CONSTRAINT uq_notification_daily_usage
                DO UPDATE SET used = u.used + 1 WHERE u.used < ?
                """, organisationId, channel.name(), day, owner(platformAccount), limit);
        return taken == 0 ? SuppressionReason.DAILY_LIMIT : null;
    }

    /** The provider clearly refused the message, so its place and its message are given back. */
    public void refused(Permit permit) {
        tx.executeWithoutResult(status -> giveBack(permit));
    }

    private void giveBack(Permit permit) {
        jdbc.update("""
                UPDATE notification_daily_usage SET used = GREATEST(used - 1, 0), refused = refused + 1
                WHERE organisation_id = ? AND channel = ? AND usage_date = ? AND account_owner = ?
                """, permit.organisationId(), permit.channel().name(), permit.day(),
                owner(permit.platformAccount()));
        if (permit.platformAccount() && SendingCredits.prepaid(permit.channel())) {
            credits.giveBack(permit.organisationId(), permit.channel());
        }
    }

    /** Messages a day through the tenant's own accounts; empty = no limit. */
    public Optional<Integer> ownDailyLimit(Long organisationId, NotificationChannel channel) {
        return ownDailyLimit(channel, channels.findByOrganisationIdAndChannel(organisationId, channel));
    }

    /**
     * A tenant pays its provider for every message except email, so a fault must not send without
     * end: the limit can be raised but not removed.
     */
    public static Optional<Integer> ownDailyLimit(NotificationChannel channel,
                                                  Optional<NotificationChannelSetting> setting) {
        return hasOwnLimit(channel)
                ? Optional.of(setting.map(NotificationChannelSetting::getOwnDailyLimit)
                        .orElse(BUILT_IN_DAILY_LIMIT))
                : Optional.empty();
    }

    public static boolean hasOwnLimit(NotificationChannel channel) {
        return channel != NotificationChannel.EMAIL;
    }

    /** Messages sent today through the tenant's own accounts. */
    public int ownSentToday(Long organisationId, NotificationChannel channel) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(used), 0) FROM notification_daily_usage
                WHERE organisation_id = ? AND channel = ? AND usage_date = ? AND account_owner = 'OWN'
                """, Integer.class, organisationId, channel.name(), today());
    }

    private int dailyLimit(Long organisationId, NotificationChannel channel) {
        return limits.findByOrganisationIdAndChannel(organisationId, channel)
                .map(NotificationPlatformLimit::getDailyLimit)
                .or(() -> limits.findByOrganisationIdIsNullAndChannel(channel)
                        .flatMap(l -> Optional.ofNullable(l.getDailyLimit())))
                .orElse(BUILT_IN_DAILY_LIMIT);
    }

    private static String owner(boolean platformAccount) {
        return platformAccount ? "PLATFORM" : "OWN";
    }
}
