package com.erp.modules.notifications.domain.dto;

import java.time.Instant;
import java.util.List;

/**
 * A tenant's prepaid SMS (ADR-0090).
 *
 * @param balance below zero when a payment was cancelled after its messages were used
 * @param low     20% of the last bundle or less is left
 * @param moves   the latest purchases, reversals and corrections; for the operator only
 */
public record SmsCreditDto(int balance, boolean low, List<Move> moves) {

    /** @param kind PURCHASE, REVERSAL or ADJUSTMENT */
    public record Move(String uid, String kind, int messages, String reason, Instant createdAt,
                       String createdBy) {
    }
}
