package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.stock.domain.dto.BatchShare;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Which batches a quantity leaves from (ADR-0083). */
class BatchAllocatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 3, 31);

    @Test
    void theBatchThatExpiresFirstGoesFirst_andTheNextFillsTheRest() {
        assertThat(take("7", "0", lot("MARCH", TODAY, "5"), lot("JUNE", TODAY.plusMonths(3), "5")))
                .containsExactly("MARCH=5", "JUNE=2");
    }

    @Test
    void aBatchIsGoodOnItsExpiryDate_andExpiredTheDayAfter() {
        assertThat(BatchAllocator.isExpired(TODAY, TODAY)).isFalse();
        assertThat(BatchAllocator.isExpired(TODAY.minusDays(1), TODAY)).isTrue();
        assertThat(BatchAllocator.isExpired(null, TODAY)).isFalse();
    }

    @Test
    void expiredStockIsUsedLast_afterStockWithNoBatch() {
        assertThat(take("6", "3", lot("OLD", TODAY.minusDays(1), "4"), lot("GOOD", null, "2")))
                .containsExactly("GOOD=2", "OLD=1 expired", "none=3");
    }

    @Test
    void whatIsMissingIsStockWithNoBatch_soNoBatchGoesBelowZero() {
        assertThat(take("9", "-2", lot("A", null, "4"), lot("EMPTY", null, "0"), lot("MINUS", null, "-1")))
                .containsExactly("A=4", "none=5");
    }

    private static BatchAllocator.Lot lot(String number, LocalDate expiry, String qty) {
        return new BatchAllocator.Lot(number, expiry, new BigDecimal(qty));
    }

    private static List<String> take(String qty, String unbatched, BatchAllocator.Lot... lots) {
        return BatchAllocator.allocate(List.of(lots), new BigDecimal(unbatched), new BigDecimal(qty),
                TODAY).stream().map(BatchAllocatorTest::text).toList();
    }

    private static String text(BatchShare s) {
        return (s.lotNumber() == null ? "none" : s.lotNumber()) + "=" + s.qty().toPlainString()
                + (s.expired() ? " expired" : "");
    }
}
