package com.erp.modules.notifications.domain.entity;

import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

/**
 * The platform operator's stop switch and daily limit for one channel (V149): for every tenant when
 * {@code organisationId} is null, for one tenant otherwise.
 */
@Getter
@Entity
@Table(name = "notification_platform_limits")
public class NotificationPlatformLimit extends UidEntity {

    @Column(name = "organisation_id", updatable = false)
    private Long organisationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, updatable = false, length = 10)
    private NotificationChannel channel;

    @Column(name = "stopped", nullable = false)
    private boolean stopped;

    @Column(name = "stop_reason", length = 200)
    private String stopReason;

    @Column(name = "daily_limit")
    private Integer dailyLimit;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected NotificationPlatformLimit() {
        // JPA
    }

    public NotificationPlatformLimit(Long organisationId, NotificationChannel channel,
                                     Long createdBy) {
        this.organisationId = organisationId;
        this.channel = channel;
        this.createdBy = createdBy;
    }

    public void stop(String reason, Long actorId) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Say why sending is stopped.");
        }
        this.stopped = true;
        this.stopReason = reason.strip();
        touch(actorId);
    }

    public void resume(Long actorId) {
        this.stopped = false;
        this.stopReason = null;
        touch(actorId);
    }

    /** Null means the default. */
    public void limitTo(Integer dailyLimit, Long actorId) {
        this.dailyLimit = dailyLimit;
        touch(actorId);
    }

    private void touch(Long actorId) {
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }
}
