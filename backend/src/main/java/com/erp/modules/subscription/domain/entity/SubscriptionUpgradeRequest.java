package com.erp.modules.subscription.domain.entity;

import com.erp.modules.subscription.domain.enums.UpgradeRequestStatus;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

/**
 * A tenant admin asking the operator for more (ADR-0075 D-6). Stored, not only notified: the
 * platform operator holds no roles, so the notification engine cannot reach them.
 */
@Getter
@Entity
@Table(name = "subscription_upgrade_requests")
public class SubscriptionUpgradeRequest extends UidEntity {

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private Long organisationId;

    @Column(name = "module_code", updatable = false, length = 40)
    private String moduleCode;

    @Column(name = "note", updatable = false, length = 500)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private UpgradeRequestStatus status = UpgradeRequestStatus.OPEN;

    @Column(name = "requested_by", nullable = false, updatable = false)
    private Long requestedBy;

    @Column(name = "handled_by")
    private Long handledBy;

    @Column(name = "handled_at")
    private Instant handledAt;

    @Column(name = "handled_note", length = 500)
    private String handledNote;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected SubscriptionUpgradeRequest() {
        // JPA
    }

    public SubscriptionUpgradeRequest(Long organisationId, String moduleCode, String note,
                                      Long requestedBy) {
        this.organisationId = organisationId;
        this.moduleCode = moduleCode;
        this.note = note;
        this.requestedBy = requestedBy;
    }

    /** The operator closes the request. Handling it twice is refused. */
    public void handle(UpgradeRequestStatus outcome, String note, Long actorId) {
        if (outcome == UpgradeRequestStatus.OPEN) {
            throw new IllegalArgumentException("Mark the request done or declined.");
        }
        if (status != UpgradeRequestStatus.OPEN) {
            throw new IllegalStateException("This request has already been handled.");
        }
        this.status = outcome;
        this.handledNote = note;
        this.handledBy = actorId;
        this.handledAt = Instant.now();
    }
}
