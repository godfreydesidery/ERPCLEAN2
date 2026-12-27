package com.erp.modules.iam.domain.dto;

import java.util.List;

/** One user holding both sides of a conflict, and the roles that give them either side. */
public record DutyConflictDto(
        String userUid,
        String username,
        String displayName,
        String conflictCode,
        String title,
        String permissionA,
        String permissionB,
        List<String> viaRoles
) {}
