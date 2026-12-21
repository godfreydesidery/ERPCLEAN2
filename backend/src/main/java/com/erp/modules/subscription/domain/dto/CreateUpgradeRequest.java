package com.erp.modules.subscription.domain.dto;

import jakarta.validation.constraints.Size;

/** A tenant admin asks for more (ADR-0075 D-6); {@code moduleCode} is the module they were on. */
public record CreateUpgradeRequest(@Size(max = 40) String moduleCode, @Size(max = 500) String note) {
}
