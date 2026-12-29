package com.erp.modules.notifications.service;

import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.notifications.domain.dto.PlatformSendingDto;
import com.erp.modules.notifications.domain.dto.PlatformSendingDto.Count;
import com.erp.modules.notifications.domain.dto.PlatformSendingDto.TenantSending;
import com.erp.modules.notifications.domain.entity.NotificationChannelSetting;
import com.erp.modules.notifications.domain.entity.NotificationPlatformLimit;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.repository.NotificationChannelSettingRepository;
import com.erp.modules.notifications.repository.NotificationPlatformLimitRepository;
import com.erp.modules.notifications.service.channel.ChannelAdapter;
import com.erp.modules.notifications.service.channel.SendingCredits;
import com.erp.modules.notifications.service.channel.SendingLimits;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlatformSendingServiceImpl implements PlatformSendingService {

    private final NotificationPlatformLimitRepository limits;
    private final NotificationChannelSettingRepository channels;
    private final OrganisationRepository organisations;
    private final List<ChannelAdapter> adapters;
    private final JdbcTemplate jdbc;
    private final SendingCredits credits;
    private final AuditService audit;

    public PlatformSendingServiceImpl(NotificationPlatformLimitRepository limits,
                                      NotificationChannelSettingRepository channels,
                                      OrganisationRepository organisations,
                                      List<ChannelAdapter> adapters,
                                      JdbcTemplate jdbc,
                                      SendingCredits credits,
                                      AuditService audit) {
        this.limits = limits;
        this.channels = channels;
        this.organisations = organisations;
        this.adapters = adapters;
        this.jdbc = jdbc;
        this.credits = credits;
        this.audit = audit;
    }

    private record Usage(Count platform, Count own, long last30Days) {

        private static final Usage NONE = new Usage(Count.NONE, Count.NONE, 0);
    }

    @Override
    @Transactional(readOnly = true)
    public PlatformSendingDto view(NotificationChannel channel, LocalDate chosen) {
        operatorId();
        requireAvailable(channel);
        LocalDate day = chosen == null ? SendingLimits.today() : chosen;
        Optional<NotificationPlatformLimit> all = limits.findByOrganisationIdIsNullAndChannel(channel);
        int byDefault = all.map(NotificationPlatformLimit::getDailyLimit)
                .orElse(SendingLimits.BUILT_IN_DAILY_LIMIT);
        Map<Long, NotificationPlatformLimit> own =
                limits.findByOrganisationIdIsNotNullAndChannel(channel).stream().collect(
                        Collectors.toMap(NotificationPlatformLimit::getOrganisationId,
                                Function.identity()));
        Map<Long, NotificationChannelSetting> settings =
                channels.findByOrganisationIdIsNotNullAndChannel(channel).stream().collect(
                        Collectors.toMap(NotificationChannelSetting::getOrganisationId,
                                Function.identity()));
        Map<Long, Usage> usage = usage(channel, day);
        Map<Long, Integer> credit = credits.balances(channel);
        List<TenantSending> tenants = organisations.findAll(Sort.by("name")).stream()
                .map(o -> row(o, Optional.ofNullable(own.get(o.getId())), byDefault,
                        usage.getOrDefault(o.getId(), Usage.NONE),
                        SendingLimits.ownDailyLimit(channel,
                                Optional.ofNullable(settings.get(o.getId()))).orElse(null),
                        credit.get(o.getId())))
                .toList();
        return new PlatformSendingDto(day, SendingLimits.today(),
                all.map(NotificationPlatformLimit::isStopped).orElse(false),
                all.map(NotificationPlatformLimit::getStopReason).orElse(null), byDefault, tenants);
    }

    @Override
    @Transactional
    public void stop(NotificationChannel channel, String organisationUid, boolean stopped,
                     String reason) {
        Long actor = operatorId();
        requireAvailable(channel);
        NotificationPlatformLimit limit = rule(channel, organisationUid, actor);
        if (stopped) {
            limit.stop(reason, actor);
        } else {
            limit.resume(actor);
        }
        save(stopped ? AuditActions.NOTIFICATION_PLATFORM_STOP
                : AuditActions.NOTIFICATION_PLATFORM_RESUME, limit, organisationUid);
    }

    @Override
    @Transactional
    public void limit(NotificationChannel channel, String organisationUid, Integer dailyLimit) {
        Long actor = operatorId();
        requireAvailable(channel);
        NotificationPlatformLimit limit = rule(channel, organisationUid, actor);
        limit.limitTo(dailyLimit, actor);
        save(AuditActions.NOTIFICATION_PLATFORM_LIMIT, limit, organisationUid);
    }

    private static TenantSending row(Organisation o, Optional<NotificationPlatformLimit> limit,
                                     int byDefault, Usage usage, Integer ownAccountLimit,
                                     Integer credit) {
        Integer own = limit.map(NotificationPlatformLimit::getDailyLimit).orElse(null);
        return new TenantSending(o.getUid(), o.getName(),
                limit.map(NotificationPlatformLimit::isStopped).orElse(false),
                limit.map(NotificationPlatformLimit::getStopReason).orElse(null),
                own, own == null ? byDefault : own,
                usage.platform(), usage.own(), ownAccountLimit, usage.last30Days(),
                credit);
    }

    private Map<Long, Usage> usage(NotificationChannel channel, LocalDate day) {
        Map<Long, Usage> found = new HashMap<>();
        jdbc.query("""
                SELECT organisation_id,
                       COALESCE(SUM(used)      FILTER (WHERE usage_date = ? AND account_owner = 'PLATFORM'), 0) AS p_used,
                       COALESCE(SUM(refused)   FILTER (WHERE usage_date = ? AND account_owner = 'PLATFORM'), 0) AS p_refused,
                       COALESCE(SUM(held_back) FILTER (WHERE usage_date = ? AND account_owner = 'PLATFORM'), 0) AS p_held,
                       COALESCE(SUM(used)      FILTER (WHERE usage_date = ? AND account_owner = 'OWN'), 0) AS o_used,
                       COALESCE(SUM(refused)   FILTER (WHERE usage_date = ? AND account_owner = 'OWN'), 0) AS o_refused,
                       COALESCE(SUM(held_back) FILTER (WHERE usage_date = ? AND account_owner = 'OWN'), 0) AS o_held,
                       COALESCE(SUM(used)      FILTER (WHERE account_owner = 'PLATFORM'), 0) AS month
                  FROM notification_daily_usage
                 WHERE channel = ? AND usage_date BETWEEN ? AND ?
                 GROUP BY organisation_id
                """, rs -> {
                    found.put(rs.getLong("organisation_id"), new Usage(
                            new Count(rs.getInt("p_used"), rs.getInt("p_refused"), rs.getInt("p_held")),
                            new Count(rs.getInt("o_used"), rs.getInt("o_refused"), rs.getInt("o_held")),
                            rs.getLong("month")));
                }, day, day, day, day, day, day, channel.name(), day.minusDays(29), day);
        return found;
    }

    private NotificationPlatformLimit rule(NotificationChannel channel, String organisationUid,
                                           Long actor) {
        if (organisationUid == null) {
            return limits.findByOrganisationIdIsNullAndChannel(channel)
                    .orElseGet(() -> new NotificationPlatformLimit(null, channel, actor));
        }
        Long organisationId = organisations.findByUid(organisationUid).map(Organisation::getId)
                .orElseThrow(() -> new NotFoundException("The tenant was not found."));
        return limits.findByOrganisationIdAndChannel(organisationId, channel)
                .orElseGet(() -> new NotificationPlatformLimit(organisationId, channel, actor));
    }

    private void save(String action, NotificationPlatformLimit limit, String organisationUid) {
        limits.saveAndFlush(limit);
        Map<String, Object> detail = new HashMap<>();
        detail.put("channel", limit.getChannel().name());
        detail.put("tenant", organisationUid == null ? "all" : organisationUid);
        detail.put("dailyLimit", limit.getDailyLimit() == null ? "default"
                : limit.getDailyLimit().toString());
        if (limit.isStopped()) {
            detail.put("reason", limit.getStopReason());
        }
        audit.record(AuditEvent.of(action, "notification_platform_limits", limit.getId(),
                limit.getUid()).detail(detail));
    }

    private void requireAvailable(NotificationChannel channel) {
        if (adapters.stream().noneMatch(a -> a.channel() == channel)) {
            throw new IllegalArgumentException("This channel is not available yet.");
        }
    }

    private static Long operatorId() {
        RequestContext.Principal principal = RequestContext.get();
        if (principal == null || principal.userId() == null || !principal.root()) {
            throw ForbiddenException.notPermitted();
        }
        return principal.userId();
    }
}
