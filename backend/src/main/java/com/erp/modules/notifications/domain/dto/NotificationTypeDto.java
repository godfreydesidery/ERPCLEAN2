package com.erp.modules.notifications.domain.dto;

/**
 * Notification type catalogue entry DTO (ADR-0024 D-10).
 */
public record NotificationTypeDto(
        Long id,
        String uid,
        Long companyId,
        String typeKey,
        String displayName,
        String description,
        String audiencePermission,
        boolean branchScoped,
        String defaultChannels,
        String severity,
        String titleTemplate,
        String bodyTemplate,
        String linkRouteTemplate,
        boolean companyEnabled,
        String status,
        boolean required,
        /** Whether this alert can be sent by email or SMS now. */
        boolean emailAvailable,
        /** Email goes only to these roles and people; both empty = everyone who holds the permission. */
        java.util.List<String> emailRoleUids,
        java.util.List<String> emailUserUids,
        /** SMS goes only to these roles and people. */
        java.util.List<String> smsRoleUids,
        java.util.List<String> smsUserUids
) {}
