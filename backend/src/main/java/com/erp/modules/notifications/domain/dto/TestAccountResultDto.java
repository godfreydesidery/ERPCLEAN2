package com.erp.modules.notifications.domain.dto;

/** @param error why it failed, in plain words; null when it was accepted */
public record TestAccountResultDto(boolean accepted, String error, NotificationAccountDto account) {
}
