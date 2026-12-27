package com.erp.modules.approvals.domain.dto;

/** A role an approval step can name: its code, and the name people know it by. */
public record ApproverRoleDto(String code, String name, boolean active) {}
