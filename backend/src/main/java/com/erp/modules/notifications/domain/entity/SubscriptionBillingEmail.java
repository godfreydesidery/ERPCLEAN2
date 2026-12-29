package com.erp.modules.notifications.domain.entity;

import com.erp.platform.common.domain.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

/**
 * One invoice or payment email to one address, and what happened to it (ADR-0089). Sending again
 * adds a new row. {@code sentTo} is empty when there was nobody to send to.
 */
@Getter
@Entity
@Table(name = "subscription_billing_emails")
public class SubscriptionBillingEmail {

    public static final String PENDING = "PENDING";
    public static final String SENT = "SENT";
    public static final String FAILED = "FAILED";
    public static final String UNKNOWN = "UNKNOWN";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "uid", nullable = false, updatable = false, length = 26)
    private String uid;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private Long organisationId;

    @Column(name = "kind", nullable = false, updatable = false, length = 10)
    private String kind;

    @Column(name = "invoice_id", updatable = false)
    private Long invoiceId;

    @Column(name = "payment_id", updatable = false)
    private Long paymentId;

    @Column(name = "event_uid", nullable = false, updatable = false, length = 26)
    private String eventUid;

    @Column(name = "sent_to", nullable = false, updatable = false, length = 160)
    private String sentTo;

    @Column(name = "status", nullable = false, length = 10)
    private String status = PENDING;

    @Column(name = "problem", length = 200)
    private String problem;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "finished_at")
    private Instant finishedAt;

    protected SubscriptionBillingEmail() {
        // JPA
    }

    public SubscriptionBillingEmail(Long organisationId, String kind, Long invoiceId,
                                    Long paymentId, String eventUid, String sentTo,
                                    Long createdBy) {
        this.organisationId = organisationId;
        this.kind = kind;
        this.invoiceId = invoiceId;
        this.paymentId = paymentId;
        this.eventUid = eventUid;
        this.sentTo = sentTo;
        this.createdBy = createdBy;
    }

    public void sent() {
        finish(SENT, null);
    }

    /** It was certainly not sent. */
    public void failed(String problem) {
        finish(FAILED, problem);
    }

    /** It may or may not have been sent, so it is not tried again by itself. */
    public void unclear(String problem) {
        finish(UNKNOWN, problem);
    }

    private void finish(String status, String problem) {
        this.status = status;
        this.problem = problem == null || problem.length() <= 200 ? problem
                : problem.substring(0, 200);
        this.finishedAt = Instant.now();
    }

    @PrePersist
    void assignUid() {
        if (uid == null) {
            uid = Ulid.next();
        }
    }
}
