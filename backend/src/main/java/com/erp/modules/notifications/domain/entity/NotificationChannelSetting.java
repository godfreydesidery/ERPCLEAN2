package com.erp.modules.notifications.domain.entity;

import com.erp.modules.notifications.domain.enums.ChannelMode;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

/** A tenant's choice for one channel (V148). No row means email by the platform, others off. */
@Getter
@Entity
@Table(name = "notification_channel_settings")
public class NotificationChannelSetting extends UidEntity {

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private Long organisationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, updatable = false, length = 10)
    private NotificationChannel channel;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 10)
    private ChannelMode mode;

    /** Messages a day through the tenant's own accounts; null = the default of the channel. */
    @Column(name = "own_daily_limit")
    private Integer ownDailyLimit;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected NotificationChannelSetting() {
        // JPA
    }

    public NotificationChannelSetting(Long organisationId, NotificationChannel channel,
                                      ChannelMode mode, Long createdBy) {
        this.organisationId = organisationId;
        this.channel = channel;
        this.mode = mode;
        this.createdBy = createdBy;
    }

    public static ChannelMode defaultMode(NotificationChannel channel) {
        return channel == NotificationChannel.EMAIL ? ChannelMode.PLATFORM : ChannelMode.OFF;
    }

    public void limitTo(Integer dailyLimit, Long actorId) {
        this.ownDailyLimit = dailyLimit;
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }

    public void change(ChannelMode mode, Long actorId) {
        this.mode = mode;
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }
}
