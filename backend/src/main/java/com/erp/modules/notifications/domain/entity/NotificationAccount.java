package com.erp.modules.notifications.domain.entity;

import com.erp.modules.notifications.domain.enums.NotificationAccountStatus;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.platform.common.domain.UidEntity;
import com.erp.platform.common.domain.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A sending account for one channel (V148): the platform's when {@code organisationId} is null, a
 * tenant's otherwise, for one company only when {@code companyId} is set. {@code secrets} holds the
 * encrypted credentials. An account can be turned on only after a successful test of its present
 * details.
 */
@Getter
@Entity
@Table(name = "notification_accounts")
public class NotificationAccount extends UidEntity {

    @Column(name = "organisation_id", updatable = false)
    private Long organisationId;

    @Column(name = "company_id", updatable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, updatable = false, length = 10)
    private NotificationChannel channel;

    @Column(name = "provider", nullable = false, updatable = false, length = 30)
    private String provider;

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    @Column(name = "priority", nullable = false)
    private int priority = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private NotificationAccountStatus status = NotificationAccountStatus.DRAFT;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "settings", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> settings = Map.of();

    @Column(name = "secrets")
    private String secrets;

    @Column(name = "last_tested_at")
    private Instant lastTestedAt;

    @Column(name = "last_sent_at")
    private Instant lastSentAt;

    @Column(name = "last_failed_at")
    private Instant lastFailedAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected NotificationAccount() {
        // JPA
    }

    public NotificationAccount(Long organisationId, Long companyId, NotificationChannel channel,
                               String provider, Long createdBy) {
        this.organisationId = organisationId;
        this.companyId = companyId;
        this.channel = channel;
        this.provider = provider;
        this.createdBy = createdBy;
        // Known before the first save, because the secrets are encrypted for this row.
        setUid(Ulid.next());
    }

    /** What the secrets are bound to when encrypted. */
    public String secretContext() {
        return "notification_accounts:" + getUid();
    }

    public void rename(String name, int priority, Long actorId) {
        this.name = name;
        this.priority = priority;
        touch(actorId);
    }

    /** New connection details: the account must be tested again before it can be turned on. */
    public void connectWith(Map<String, String> settings, String secrets, Long actorId) {
        this.settings = Map.copyOf(settings);
        this.secrets = secrets;
        this.lastTestedAt = null;
        this.status = NotificationAccountStatus.DRAFT;
        touch(actorId);
    }

    public void tested(Instant at) {
        this.lastTestedAt = at;
        this.lastError = null;
    }

    public void changeStatus(NotificationAccountStatus next, Long actorId) {
        if (next == NotificationAccountStatus.ACTIVE && lastTestedAt == null) {
            throw new IllegalStateException("An untested account cannot be turned on.");
        }
        if (next == NotificationAccountStatus.ARCHIVED) {
            this.secrets = null;
        }
        this.status = next;
        touch(actorId);
    }

    public boolean isArchived() {
        return status == NotificationAccountStatus.ARCHIVED;
    }

    private void touch(Long actorId) {
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }
}
