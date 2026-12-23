package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.PosTillHealthDto;
import com.erp.modules.sales.domain.enums.OfflineReviewKind;
import com.erp.modules.sales.repository.PosOfflinePeriodRepository;
import com.erp.modules.sales.repository.PosOfflineReviewRepository;
import com.erp.modules.sales.repository.PosSessionRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Four grouped reads over the branch's tills — shifts, open-shift sales, offline periods, open
 * review items — whatever the number of tills. The till list itself (with who holds each open
 * shift) comes from {@link PosTillService#listTillsByBranch}, which also applies the company scope.
 */
@Service
public class PosTillHealthServiceImpl implements PosTillHealthService {

    private final PosTillService tillService;
    private final PosSessionRepository sessions;
    private final PosOfflinePeriodRepository offlinePeriods;
    private final PosOfflineReviewRepository offlineReviews;

    public PosTillHealthServiceImpl(PosTillService tillService,
                                    PosSessionRepository sessions,
                                    PosOfflinePeriodRepository offlinePeriods,
                                    PosOfflineReviewRepository offlineReviews) {
        this.tillService = tillService;
        this.sessions = sessions;
        this.offlinePeriods = offlinePeriods;
        this.offlineReviews = offlineReviews;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PosTillHealthDto> listTillHealth(Long companyId, Long branchId) {
        // Scope-checked (company) and named (open-shift cashier) by the till service.
        List<PosTillDto> tills = tillService.listTillsByBranch(companyId, branchId);
        if (tills.isEmpty()) {
            return List.of();
        }
        List<Long> ids = tills.stream().map(PosTillDto::id).toList();

        Map<Long, PosSessionRepository.TillShiftTimes> shifts =
                byTill(sessions.findShiftTimesByCompanyIdAndTillIds(companyId, ids),
                        PosSessionRepository.TillShiftTimes::getTillId);

        Instant earliestOpen = tills.stream()
                .map(PosTillDto::openSessionOpenedAt)
                .filter(Objects::nonNull)
                .min(Instant::compareTo)
                .orElse(null);
        Map<Long, Instant> lastSale = earliestOpen == null ? Map.of()
                : sessions.findLastOpenShiftSaleByCompanyIdAndTillIds(companyId, ids, earliestOpen)
                        .stream()
                        .filter(r -> r.getLastSaleAt() != null)
                        .collect(Collectors.toMap(PosSessionRepository.TillLastSale::getTillId,
                                PosSessionRepository.TillLastSale::getLastSaleAt, (a, b) -> a));

        Map<Long, PosOfflinePeriodRepository.TillOfflineTimes> offline =
                byTill(offlinePeriods.findOfflineTimesByCompanyIdAndTillIds(companyId, ids),
                        PosOfflinePeriodRepository.TillOfflineTimes::getTillId);

        Map<Long, long[]> reviews = new HashMap<>(); // tillId → {open, held}
        for (var row : offlineReviews.countOpenByCompanyIdAndTillIds(companyId, ids)) {
            long[] counts = reviews.computeIfAbsent(row.getTillId(), k -> new long[2]);
            counts[0] += row.getTotal();
            if (row.getKind() == OfflineReviewKind.HELD) {
                counts[1] += row.getTotal();
            }
        }

        return tills.stream().map(t -> {
            var shift = shifts.get(t.id());
            var off = offline.get(t.id());
            long[] counts = reviews.getOrDefault(t.id(), new long[2]);
            Instant openedAt = shift == null ? null : shift.getLastOpenedAt();
            Instant closedAt = shift == null ? null : shift.getLastClosedAt();
            Instant saleAt = lastSale.get(t.id());
            Instant syncAt = off == null ? null : off.getLastSyncAt();
            Instant offlineAt = off == null ? null : off.getLastOfflineStartedAt();
            return new PosTillHealthDto(
                    t.uid(), t.code(), t.name(), t.status(),
                    t.mobileUserId() != null, t.offlineAllowed(),
                    t.hasOpenSession(), t.openSessionUid(), t.openSessionCashierName(),
                    t.openSessionOpenedAt(),
                    saleAt, openedAt, closedAt, syncAt, offlineAt,
                    counts[0], counts[1],
                    latest(openedAt, closedAt, saleAt, syncAt));
        }).toList();
    }

    private static <T> Map<Long, T> byTill(List<T> rows, Function<T, Long> tillId) {
        return rows.stream().collect(Collectors.toMap(tillId, Function.identity(), (a, b) -> a));
    }

    /** The newest non-null instant, or null when there is none. */
    static Instant latest(Instant... times) {
        return Stream.of(times).filter(Objects::nonNull).max(Instant::compareTo).orElse(null);
    }
}
