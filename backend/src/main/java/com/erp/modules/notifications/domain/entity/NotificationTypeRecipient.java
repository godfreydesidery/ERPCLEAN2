package com.erp.modules.notifications.domain.entity;

import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.platform.common.domain.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

/** One role or one user chosen to get an alert on a channel (V148). Rows are replaced, not edited. */
@Getter
@Entity
@Table(name = "notification_type_recipients")
public class NotificationTypeRecipient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "uid", nullable = false, updatable = false, length = 26)
    private String uid = Ulid.next();

    @Column(name = "notification_type_id", nullable = false, updatable = false)
    private Long notificationTypeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, updatable = false, length = 10)
    private NotificationChannel channel;

    @Column(name = "role_id", updatable = false)
    private Long roleId;

    @Column(name = "user_id", updatable = false)
    private Long userId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    protected NotificationTypeRecipient() {
        // JPA
    }

    private NotificationTypeRecipient(Long typeId, NotificationChannel channel, Long roleId,
                                      Long userId, Long createdBy) {
        this.notificationTypeId = typeId;
        this.channel = channel;
        this.roleId = roleId;
        this.userId = userId;
        this.createdBy = createdBy;
    }

    public static NotificationTypeRecipient role(Long typeId, NotificationChannel channel,
                                                 Long roleId, Long createdBy) {
        return new NotificationTypeRecipient(typeId, channel, roleId, null, createdBy);
    }

    public static NotificationTypeRecipient user(Long typeId, NotificationChannel channel,
                                                 Long userId, Long createdBy) {
        return new NotificationTypeRecipient(typeId, channel, null, userId, createdBy);
    }
}
