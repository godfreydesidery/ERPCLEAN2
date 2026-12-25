package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.entity.PosOfflinePeriod;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PosOfflinePeriodRepository extends JpaRepository<PosOfflinePeriod, Long> {

    Optional<PosOfflinePeriod> findByCompanyIdAndClientKey(Long companyId, String clientKey);

    Page<PosOfflinePeriod> findByCompanyIdAndBranchIdOrderByStartedAtDesc(Long companyId, Long branchId,
                                                                          Pageable pageable);

    /** Per till: when it last uploaded offline work, and when it last went offline (G-54). */
    interface TillOfflineTimes {
        Long getTillId();

        Instant getLastSyncAt();

        Instant getLastOfflineStartedAt();
    }

    @Query("""
            SELECT p.posTillId AS tillId, MAX(p.syncedAt) AS lastSyncAt,
                   MAX(p.startedAt) AS lastOfflineStartedAt
            FROM PosOfflinePeriod p
            WHERE p.companyId = :companyId AND p.posTillId IN :tillIds
            GROUP BY p.posTillId
            """)
    List<TillOfflineTimes> findOfflineTimesByCompanyIdAndTillIds(
            @Param("companyId") Long companyId, @Param("tillIds") Collection<Long> tillIds);
}
