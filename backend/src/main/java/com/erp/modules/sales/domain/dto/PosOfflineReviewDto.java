package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.OfflineReviewKind;
import com.erp.modules.sales.domain.enums.OfflineReviewStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * One item on the offline review list (ADR-0068 D-8), with the names a manager reads — never ids.
 * {@code heldRequest} is the sale exactly as the till rang it (JSON), only for a HELD item.
 */
public record PosOfflineReviewDto(
        String uid,
        OfflineReviewKind kind,
        OfflineReviewStatus status,
        String offlineNumber,
        String detail,
        String tillName,
        String invoiceUid,
        String invoiceNumber,
        String heldRequest,
        Instant createdAt,
        String acknowledgedByName,
        Instant acknowledgedAt,
        String acknowledgeNote,
        /**
         * ADR-0076: true for an OPEN held sale whose shift is already closed, so a manager may
         * book it into that shift ("Post sale"). Other offline rules are re-checked on posting.
         */
        boolean postable,
        /** ADR-0076: the held sale's cash (net of change) that posting moves out of over/short. */
        BigDecimal heldCashAmount,
        /** The shift the sale was rung in, when known. */
        String sessionNumber,
        /**
         * ADR-0078: the lines of a postable held sale that need IMEI / serial numbers before it can
         * be posted. Empty for every other row.
         */
        List<SerialLine> serialLines
) {
    /** One line needing numbers: its position in the held sale, and how many units it sold. */
    public record SerialLine(int lineIndex, Long productId, String productName,
                             BigDecimal quantity) {
    }
}
