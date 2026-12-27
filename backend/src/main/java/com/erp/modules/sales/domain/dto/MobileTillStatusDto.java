package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The caller's Mobile POS state at their current branch (ADR-0074 D-3, D-5): whether they can sell
 * now, and if not the ONE reason, plus the defaults the Quick sale screen sells with.
 *
 * <p>{@code reason} is a stable code for the app ({@code NOT_IN_PLAN}, {@code NO_PERMISSION},
 * {@code NO_AGENT}, {@code TILL_INACTIVE}, {@code TILL_LIMIT}, {@code NO_CASH_ACCOUNT},
 * {@code SHIFT_TOO_OLD}, {@code READ_ONLY}); {@code message} is the user-safe sentence to show. Both
 * are null when {@code canSell} is true.
 *
 * <p>The till and session fields are null until the caller's phone till exists / has an open shift.
 * With {@code SHIFT_TOO_OLD} they name the old shift, so the app can send the user to close it.
 */
public record MobileTillStatusDto(
        boolean canSell,
        String reason,
        String message,
        Long companyId,
        Long branchId,
        /** The company's base currency: every Quick sale is in it. */
        String currency,
        /** The company's walk-in customer, the default for every Quick sale; null if it has none. */
        Long walkInCustomerId,
        String walkInCustomerUid,
        String walkInCustomerName,
        String tillUid,
        String tillName,
        String sessionUid,
        String sessionNumber,
        Instant sessionOpenedAt,
        /** Finalised sales on the open shift (an int: a long would be written as a JSON string). */
        int salesCount,
        /** The open shift's sales; null for a seller who counts blind (#563 P7). */
        BigDecimal salesTotal) {
}
