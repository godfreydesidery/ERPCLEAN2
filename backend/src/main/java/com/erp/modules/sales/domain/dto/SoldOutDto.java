package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * An item that is sold out, or nearly, at a branch today (ADR-0085 A-1). {@code limitQty} is what was
 * left at {@code markedAt} (0 = sold out); {@code remaining} is what is left now. In base units.
 */
public record SoldOutDto(
        String uid,
        String productUid,
        Long productId,
        String productName,
        BigDecimal limitQty,
        BigDecimal remaining,
        String markedByName,
        Instant markedAt
) {}
