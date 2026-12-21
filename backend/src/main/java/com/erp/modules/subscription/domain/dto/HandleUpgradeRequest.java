package com.erp.modules.subscription.domain.dto;

import com.erp.modules.subscription.domain.enums.UpgradeRequestStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The operator closes an upgrade request: DONE or DECLINED (ADR-0075 D-6). */
public record HandleUpgradeRequest(@NotNull UpgradeRequestStatus status,
                                   @Size(max = 500) String note) {
}
