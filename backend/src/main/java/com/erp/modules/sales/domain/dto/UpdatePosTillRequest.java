package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.Size;

/**
 * Changes a till (ADR-0084 A-1).
 *
 * @param name           absent = unchanged
 * @param safeAccountUid the till's safe; null = the till has no safe
 */
public record UpdatePosTillRequest(@Size(max = 60) String name, String safeAccountUid) {}
