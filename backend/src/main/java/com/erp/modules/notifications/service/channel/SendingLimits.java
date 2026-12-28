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

    public SendingLimits(NotificationPlatformLimitRepository limits,
                         NotificationChannelSettingRepository channels, JdbcTemplate jdbc) {
        this.limits = limits;
        this.channels = channels;
        this.jdbc = jdbc;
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

    /** Takes one place in the tenant's day, or says why there is none. Call outside a transaction. */
    public Permit take(Long organisationId, NotificationChannel channel, boolean platformAccount) {
        LocalDate day = today();
        boolean stopped = platformAccount ? platformStoppedFor(organisationId, channel)
                : stoppedForAll(channel);
        SuppressionReason blocked = stopped ? SuppressionReason.PLATFORM_STOPPED : null;
        if (blocked == null) {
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
            if (taken == 0) {
                blocked = SuppressionReason.DAILY_LIMIT;
            }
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

    /** The provider clearly refused the message, so its place is given back. */
    public void refused(Permit permit) {
        jdbc.update("""
                UPDATE notification_daily_usage SET used = GREATEST(used - 1, 0), refused = refused + 1
                WHERE organisation_id = ? AND channel = ? AND usage_date = ? AND account_owner = ?
                """, permit.organisationId(), permit.channel().name(), permit.day(),
                owner(permit.platformAccount()));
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
