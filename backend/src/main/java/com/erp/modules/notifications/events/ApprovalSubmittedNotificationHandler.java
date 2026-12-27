package com.erp.modules.notifications.events;

import com.erp.modules.approvals.domain.dto.ApprovalSubmittedPayload;
import com.erp.modules.notifications.service.NotificationNames;
import com.erp.modules.notifications.service.NotificationTrigger;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventHandler;
import com.erp.platform.events.DomainEventType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Notification handler for {@code APPROVAL.SUBMITTED} → {@code APPROVAL_PENDING} (ADR-0024 D-4/D-8).
 *
 * <p>Consumes the EXISTING {@code APPROVAL.SUBMITTED} event emitted by the approvals engine
 * (ADR-0022 D-10) — NOT a new event. The approval type ({@code APPROVAL_PENDING}) is seeded and
 * dormant until the approvals engine ships (BR-NOTIF-14).
 *
 * <p>The audience is dynamic: the approver permission carried in the payload (ADR-0022) determines
 * who should be notified, overriding the type catalogue's static {@code audience_permission}.
 */
@Component
public class ApprovalSubmittedNotificationHandler implements DomainEventHandler {

    private static final Logger log = LoggerFactory.getLogger(ApprovalSubmittedNotificationHandler.class);
    static final String CONSUMER = "NOTIFICATIONS.APPROVAL_SUBMITTED";

    /**
     * Fallback approver permission when none is derivable from the payload.
     * The seeded APPROVAL_PENDING type uses this as its catalogue default.
     */
    static final String DEFAULT_APPROVER_PERM = "PURCHASE.PO.APPROVE";

    private final NotificationDispatcherCore core;
    private final ObjectMapper               objectMapper;
    private final NotificationNames          names;

    public ApprovalSubmittedNotificationHandler(NotificationDispatcherCore core,
                                                 ObjectMapper objectMapper,
                                             NotificationNames names) {
        this.core         = core;
        this.objectMapper = objectMapper;
        this.names        = names;
    }

    @Override
    public String eventType() {
        return DomainEventType.APPROVAL_SUBMITTED;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(DomainEvent event) {
        ApprovalSubmittedPayload payload = deserialise(event.getPayload());
        Map<String, String> vals = new HashMap<>();
        vals.put("documentType", readable(payload.documentType()));
        // The template's placeholder is {documentUid}; people need the number.
        vals.put("documentUid",  Objects.requireNonNullElse(names.approvalDocumentNumber(
                event.getCompanyId(), payload.documentType(), payload.documentUid()), ""));
        vals.put("submittedBy",  Objects.requireNonNullElse(names.user(payload.submittedByUserId()), "a colleague"));
        vals.put("sourceUid",    payload.requestUid());

        // Dynamic audience: the approver permission from the payload, falling back to catalogue default
        // The approvals payload (ADR-0022) does not carry the approver perm directly; the notification
        // type catalogue row's audience_permission is used as the audience (null override = use catalogue).
        NotificationTrigger trigger = NotificationDispatcherCore.buildTrigger(
                event.getCompanyId(), event.getBranchId(),
                "APPROVAL_PENDING", null, // null → use catalogue's audience_permission
                DomainEventType.AGG_APPROVAL_REQUEST, payload.requestUid(),
                vals, event.getUid());

        core.dispatch(CONSUMER, event, trigger);
    }

    /** PURCHASE_ORDER → "Purchase order". */
    static String readable(String documentType) {
        if (documentType == null || documentType.isBlank()) {
            return "Document";
        }
        String words = documentType.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    private ApprovalSubmittedPayload deserialise(String json) {
        try {
            return objectMapper.readValue(json, ApprovalSubmittedPayload.class);
        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    "Cannot deserialise ApprovalSubmittedPayload: " + ex.getMessage(), ex);
        }
    }
}
