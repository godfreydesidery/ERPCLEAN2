package com.erp.modules.notifications.domain.dto;

import java.util.List;

/** The roles and people who hold an alert's permission, so may be chosen to receive it. */
public record AlertRecipientOptionsDto(List<RoleOption> roles, List<UserOption> users) {

    public record RoleOption(String uid, String name) {
    }

    /** @param hasEmail whether an email address is saved for this person */
    public record UserOption(String uid, String name, boolean hasEmail) {
    }
}
