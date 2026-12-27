package com.erp.modules.notifications.service;

import com.erp.modules.iam.service.UserLookupService;
import com.erp.modules.notifications.domain.dto.NotificationDeliveryDto;
import com.erp.modules.notifications.domain.entity.NotificationDelivery;
import com.erp.modules.notifications.repository.NotificationDeliveryRepository;
import java.util.Map;
import java.util.Objects;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin delivery-log read (ADR-0024 D-11, FR-NOTIF-12).
 * Not a full interface+impl pair — it is a query-only service (no mutations).
 */
@Service
@Transactional(readOnly = true)
public class NotificationDeliveryQuery {

    private final NotificationDeliveryRepository deliveries;
    private final UserLookupService userLookup;

    public NotificationDeliveryQuery(NotificationDeliveryRepository deliveries,
                                     UserLookupService userLookup) {
        this.deliveries = deliveries;
        this.userLookup = userLookup;
    }

    public Page<NotificationDeliveryDto> listByCompany(Long companyId, Pageable pageable) {
        return named(deliveries.findByCompanyId(companyId, pageable));
    }

    public Page<NotificationDeliveryDto> listByCompanyAndChannel(Long companyId, String channel,
                                                                   Pageable pageable) {
        return named(deliveries.findByCompanyIdAndChannel(companyId, channel, pageable));
    }

    public Page<NotificationDeliveryDto> listByCompanyAndOutcome(Long companyId, String outcome,
                                                                   Pageable pageable) {
        return named(deliveries.findByCompanyIdAndOutcome(companyId, outcome, pageable));
    }

    /** With the recipients' names, for people who may not read the user list (#563 W19). */
    private Page<NotificationDeliveryDto> named(Page<NotificationDelivery> page) {
        Map<Long, String> names = userLookup.displayNamesByIds(page.getContent().stream()
                .map(NotificationDelivery::getRecipientUserId).filter(Objects::nonNull)
                .distinct().toList());
        return page.map(d -> toDto(d,
                d.getRecipientUserId() == null ? null : names.get(d.getRecipientUserId())));
    }

    private static NotificationDeliveryDto toDto(NotificationDelivery d, String recipientName) {
        return new NotificationDeliveryDto(
                d.getId(), d.getUid(), d.getNotificationId(), d.getCompanyId(),
                d.getTypeKey(), d.getRecipientUserId(), recipientName, d.getChannel(),
                d.getOutcome(), d.getSuppressionReason(), d.getAttemptNo(),
                d.getError(), d.getTriggerKey(), d.getAttemptedAt(), d.getCompletedAt());
    }
}
