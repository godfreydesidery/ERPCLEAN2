package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.BatchShare;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Which batches a quantity leaves from (ADR-0083): in-date batches first, earliest expiry first; then
 * stock with no batch; expired batches only when nothing else is left. Whatever is still missing is
 * stock with no batch, which is how an oversold item goes below zero.
 */
final class BatchAllocator {

    /** One batch and how much of it can be used. */
    record Lot(String lotNumber, LocalDate expiryDate, BigDecimal available) {
    }

    private BatchAllocator() {
    }

    /** A batch can still be used on its expiry date; it has expired the day after. */
    static boolean isExpired(LocalDate expiryDate, LocalDate today) {
        return expiryDate != null && expiryDate.isBefore(today);
    }

    /** @param lots earliest expiry first */
    static List<BatchShare> allocate(List<Lot> lots, BigDecimal unbatched, BigDecimal qty,
                                     LocalDate today) {
        List<BatchShare> out = new ArrayList<>();
        BigDecimal left = takeFrom(lots, false, qty, today, out);
        BigDecimal loose = left.min(unbatched.max(BigDecimal.ZERO));
        left = takeFrom(lots, true, left.subtract(loose), today, out);
        loose = loose.add(left);
        if (loose.signum() > 0) {
            out.add(new BatchShare(null, null, loose, false));
        }
        return out;
    }

    private static BigDecimal takeFrom(List<Lot> lots, boolean expired, BigDecimal qty,
                                       LocalDate today, List<BatchShare> out) {
        BigDecimal left = qty;
        for (Lot lot : lots) {
            if (left.signum() <= 0) {
                break;
            }
            if (lot.available().signum() <= 0 || isExpired(lot.expiryDate(), today) != expired) {
                continue;
            }
            BigDecimal take = left.min(lot.available());
            out.add(new BatchShare(lot.lotNumber(), lot.expiryDate(), take, expired));
            left = left.subtract(take);
        }
        return left;
    }
}
