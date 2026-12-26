package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.PosTillHealthDto;
import com.erp.modules.sales.domain.enums.OfflineReviewKind;
import com.erp.modules.sales.repository.PosOfflinePeriodRepository;
import com.erp.modules.sales.repository.PosOfflineReviewRepository;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.platform.common.domain.MasterStatus;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** G-54 / POS-G32 — the till health rows are assembled from four grouped reads. */
class PosTillHealthServiceImplTest {

    private static final long CO = 3L;
    private static final long BR = 4L;
    private static final Instant T0 = Instant.parse("2026-12-23T06:00:00Z");

    private PosTillService tills;
    private PosSessionRepository sessions;
    private PosOfflinePeriodRepository periods;
    private PosOfflineReviewRepository reviews;
    private PosTillHealthServiceImpl service;

    @BeforeEach
    void setUp() {
        tills = mock(PosTillService.class);
        sessions = mock(PosSessionRepository.class);
        periods = mock(PosOfflinePeriodRepository.class);
        reviews = mock(PosOfflineReviewRepository.class);
        service = new PosTillHealthServiceImpl(tills, sessions, periods, reviews);
    }

    private static PosTillDto till(long id, Instant openedAt) {
        return new PosTillDto(id, "T-" + id, CO, BR, "T" + id, "Till " + id, 1L, MasterStatus.ACTIVE,
                openedAt != null, openedAt == null ? null : "S-" + id, openedAt == null ? null : 9L,
                openedAt == null ? null : "Asha", openedAt, true, null, null, null, false);
    }

    @Test
    void noTills_readsNothingElse() {
        when(tills.listTillsByBranch(CO, BR)).thenReturn(List.of());

        assertThat(service.listTillHealth(CO, BR)).isEmpty();
        verify(sessions, never()).findShiftTimesByCompanyIdAndTillIds(anyLong(), anyCollection());
    }

    @Test
    void rows_carryTheOpenShiftLastSaleSyncAndReviewCounts() {
        when(tills.listTillsByBranch(CO, BR)).thenReturn(List.of(till(1, T0), till(2, null)));

        var shift = mock(PosSessionRepository.TillShiftTimes.class);
        when(shift.getTillId()).thenReturn(1L);
        when(shift.getLastOpenedAt()).thenReturn(T0);
        when(shift.getLastClosedAt()).thenReturn(T0.minusSeconds(3600));
        when(sessions.findShiftTimesByCompanyIdAndTillIds(eq(CO), anyCollection())).thenReturn(List.of(shift));

        var sale = mock(PosSessionRepository.TillLastSale.class);
        when(sale.getTillId()).thenReturn(1L);
        when(sale.getLastSaleAt()).thenReturn(T0.plusSeconds(900));
        when(sessions.findLastOpenShiftSaleByCompanyIdAndTillIds(eq(CO), anyCollection(), eq(T0)))
                .thenReturn(List.of(sale));

        var off = mock(PosOfflinePeriodRepository.TillOfflineTimes.class);
        when(off.getTillId()).thenReturn(1L);
        when(off.getLastSyncAt()).thenReturn(T0.plusSeconds(1800));
        when(off.getLastOfflineStartedAt()).thenReturn(T0.plusSeconds(1000));
        when(periods.findOfflineTimesByCompanyIdAndTillIds(eq(CO), anyCollection())).thenReturn(List.of(off));

        var held = mock(PosOfflineReviewRepository.TillReviewCount.class);
        when(held.getTillId()).thenReturn(1L);
        when(held.getKind()).thenReturn(OfflineReviewKind.HELD);
        when(held.getTotal()).thenReturn(2L);
        var price = mock(PosOfflineReviewRepository.TillReviewCount.class);
        when(price.getTillId()).thenReturn(1L);
        when(price.getKind()).thenReturn(OfflineReviewKind.PRICE_DIFFERENCE);
        when(price.getTotal()).thenReturn(3L);
        when(reviews.countOpenByCompanyIdAndTillIds(eq(CO), anyCollection())).thenReturn(List.of(held, price));

        List<PosTillHealthDto> rows = service.listTillHealth(CO, BR);

        PosTillHealthDto busy = rows.get(0);
        assertThat(busy.shiftOpen()).isTrue();
        assertThat(busy.openCashierName()).isEqualTo("Asha");
        assertThat(busy.lastSaleAt()).isEqualTo(T0.plusSeconds(900));
        assertThat(busy.lastSyncAt()).isEqualTo(T0.plusSeconds(1800));
        assertThat(busy.openReviewCount()).isEqualTo(5);
        assertThat(busy.heldCount()).isEqualTo(2);
        assertThat(busy.lastContactAt()).as("the newest thing the till did").isEqualTo(T0.plusSeconds(1800));

        PosTillHealthDto idle = rows.get(1);
        assertThat(idle.shiftOpen()).isFalse();
        assertThat(idle.lastContactAt()).isNull();
        assertThat(idle.openReviewCount()).isZero();
    }

    @Test
    void noOpenShift_skipsTheSalesRead() {
        when(tills.listTillsByBranch(CO, BR)).thenReturn(List.of(till(2, null)));

        service.listTillHealth(CO, BR);

        verify(sessions, never()).findLastOpenShiftSaleByCompanyIdAndTillIds(anyLong(), anyCollection(), any());
    }

    @Test
    void latest_ignoresNulls() {
        assertThat(PosTillHealthServiceImpl.latest(null, T0, null, T0.minusSeconds(1))).isEqualTo(T0);
        assertThat(PosTillHealthServiceImpl.latest(null, null)).isNull();
    }
}
