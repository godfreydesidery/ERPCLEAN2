package com.erp.modules.notifications.domain.enums;

/** Life of a sending account: tested before it is turned on, credentials erased when archived. */
public enum NotificationAccountStatus {
    DRAFT,
    ACTIVE,
    INACTIVE,
    ARCHIVED
}
