package com.erp.modules.gl.domain.dto;

import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /gl/periods/uid/{uid}/close} (G-32, owner ruling 2026-12-23).
 *
 * <p>A period with open pre-close warnings is refused unless the user ticks "Close anyway"
 * ({@code closeAnyway = true}) and types a {@code reason}. Both are ignored when the checklist is
 * clean. The whole body is optional so a clean period still closes with an empty request.
 */
public record ClosePeriodRequest(
        Boolean closeAnyway,
        @Size(max = ClosePeriodRequest.REASON_MAX,
              message = "Keep the reason to " + ClosePeriodRequest.REASON_MAX + " characters or fewer.")
        String reason
) {
    /** Longest override reason kept in the audit detail. */
    public static final int REASON_MAX = 500;

    /** True when the user explicitly chose to close despite warnings. */
    public boolean isCloseAnyway() {
        return Boolean.TRUE.equals(closeAnyway);
    }

    /** The reason, trimmed; empty when none was typed. */
    public String trimmedReason() {
        return reason == null ? "" : reason.trim();
    }
}
