package com.erp.modules.bi.domain.dto;

import com.erp.modules.bi.domain.enums.AuditPackSection;

/**
 * Whether one audit-pack section is in the workbook, and a user-safe note on its basis (e.g.
 * "current figures, not as at the period end") or on why it was left out.
 */
public record AuditPackSectionDto(AuditPackSection section, String title, boolean included,
                                  String note) {}
