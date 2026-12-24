package com.erp.modules.sales.domain.dto;

import com.erp.platform.common.domain.MasterStatus;
import java.time.Instant;

/**
 * One till's sync health, as far as the server can tell from what tills already send it (G-54,
 * POS-G32). Tills do not report a heartbeat, their app version or their unsent queue yet, so
 * "last contact" is the newest thing the till is KNOWN to have done here: opened or closed a
 * shift, rung a sale in its open shift, or uploaded offline work. A till that is switched on but
 * idle looks the same as one that is switched off.
 *
 * @param lastSaleAt          newest sale in the till's OPEN shift; null with no open shift
 * @param lastShiftOpenedAt   when its most recent shift opened (open or not)
 * @param lastShiftClosedAt   when its most recent closed shift closed
 * @param lastSyncAt          when it last uploaded an offline period (ADR-0068)
 * @param lastOfflineAt       when its most recent uploaded offline period started
 * @param openReviewCount     offline sales still waiting on a manager (all kinds, incl. held)
 * @param heldCount           of those, sales HELD and not posted (the upload could not book them)
 * @param lastContactAt       the newest of the times above; null when the till never did anything
 */
public record PosTillHealthDto(
        String tillUid,
        String code,
        String name,
        MasterStatus status,
        boolean mobile,
        boolean offlineAllowed,
        boolean shiftOpen,
        String openSessionUid,
        String openCashierName,
        Instant openSince,
        Instant lastSaleAt,
        Instant lastShiftOpenedAt,
        Instant lastShiftClosedAt,
        Instant lastSyncAt,
        Instant lastOfflineAt,
        long openReviewCount,
        long heldCount,
        Instant lastContactAt) {
}
