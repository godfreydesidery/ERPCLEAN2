package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PosSessionRepository extends JpaRepository<PosSession, Long> {

    Optional<PosSession> findByUid(String uid);

    /** Company-scoped by-id lookup (tenant rule: never a bare findById in a service). */
    Optional<PosSession> findByCompanyIdAndId(Long companyId, Long id);

    /** Several sessions of one company at once (offline review list, ADR-0076). */
    List<PosSession> findByCompanyIdAndIdIn(Long companyId, java.util.Collection<Long> ids);

    /** ADR-0068 D-4: the server shift created for a shift a till opened offline. */
    Optional<PosSession> findByCompanyIdAndOfflineClientKey(Long companyId, String offlineClientKey);

    @Query("SELECT s.companyId FROM PosSession s WHERE s.uid = :uid")
    Optional<Long> findCompanyIdByUid(@Param("uid") String uid);

    Optional<PosSession> findByPosTillIdAndStatus(Long posTillId, PosSessionStatus status);

    /** The shift that ran on a till before the given moment (ADR-0092). */
    Optional<PosSession> findFirstByCompanyIdAndPosTillIdAndStatusNotAndOpenedAtLessThanOrderByOpenedAtDescIdDesc(
            Long companyId, Long posTillId, PosSessionStatus status, java.time.Instant openedBefore);

    /** ADR-0084 A-7: the shift this cashier has open, on any till of the company. */
    Optional<PosSession> findFirstByCompanyIdAndCashierIdAndStatus(Long companyId, Long cashierId,
                                                                   PosSessionStatus status);

    /**
     * Paged sessions for a company, <b>newest first</b>. The explicit order is load-bearing: the
     * till app reads page 0 to find the cashier's still-OPEN shift after a restart, and an
     * unordered page 0 can bury that row once the company has more lifetime sessions than fit on
     * one page — the shift then looks lost and the till reads as permanently occupied.
     */
    @Query(value = """
            SELECT s FROM PosSession s
            WHERE s.companyId = :companyId
            ORDER BY s.openedAt DESC, s.id DESC
            """,
            countQuery = "SELECT COUNT(s) FROM PosSession s WHERE s.companyId = :companyId")
    Page<PosSession> findByCompanyId(@Param("companyId") Long companyId, Pageable pageable);

    /**
     * Paged sessions filtered by status — used by the POS checkout to load only OPEN sessions.
     * Same newest-first order as {@link #findByCompanyId(Long, Pageable)} for the same reason.
     */
    @Query(value = """
            SELECT s FROM PosSession s
            WHERE s.companyId = :companyId
              AND s.status = :status
            ORDER BY s.openedAt DESC, s.id DESC
            """,
            countQuery = """
            SELECT COUNT(s) FROM PosSession s
            WHERE s.companyId = :companyId
              AND s.status = :status
            """)
    Page<PosSession> findByCompanyIdAndStatus(@Param("companyId") Long companyId,
                                              @Param("status") PosSessionStatus status,
                                              Pageable pageable);

    /** All invoices for reconciliation total computation. */
    @Query("""
            SELECT s FROM PosSession s
            WHERE s.companyId = :companyId
              AND s.status = :status
            """)
    List<PosSession> findByCompanyIdAndStatus(
            @Param("companyId") Long companyId,
            @Param("status") PosSessionStatus status);

    /** Sessions in a status closed inside [from, to) — the period-close pre-check. */
    long countByCompanyIdAndStatusAndClosedAtGreaterThanEqualAndClosedAtLessThan(
            Long companyId, PosSessionStatus status, java.time.Instant from, java.time.Instant to);

    /** Per till: when its most recent shift opened and closed (the till health view, G-54). */
    interface TillShiftTimes {
        Long getTillId();

        java.time.Instant getLastOpenedAt();

        java.time.Instant getLastClosedAt();
    }

    @Query("""
            SELECT s.posTillId AS tillId, MAX(s.openedAt) AS lastOpenedAt,
                   MAX(s.closedAt) AS lastClosedAt
            FROM PosSession s
            WHERE s.companyId = :companyId AND s.posTillId IN :tillIds
            GROUP BY s.posTillId
            """)
    List<TillShiftTimes> findShiftTimesByCompanyIdAndTillIds(
            @Param("companyId") Long companyId,
            @Param("tillIds") java.util.Collection<Long> tillIds);

    /** Per till: the time of the last sale rung in its OPEN shift (the till health view, G-54). */
    interface TillLastSale {
        Long getTillId();

        java.time.Instant getLastSaleAt();
    }

    /**
     * The newest invoice of each till's open shift. Bounded by {@code since} (the earliest open
     * shift's start) so the read walks the company's recent invoices by the created-at index
     * rather than every invoice the branch ever made.
     */
    @Query("""
            SELECT s.posTillId AS tillId, MAX(i.createdAt) AS lastSaleAt
            FROM SalesInvoice i, PosSession s
            WHERE i.posSessionId = s.id
              AND i.companyId = :companyId AND s.companyId = :companyId
              AND s.status = com.erp.modules.sales.domain.enums.PosSessionStatus.OPEN
              AND s.posTillId IN :tillIds
              AND i.createdAt >= :since
            GROUP BY s.posTillId
            """)
    List<TillLastSale> findLastOpenShiftSaleByCompanyIdAndTillIds(
            @Param("companyId") Long companyId,
            @Param("tillIds") java.util.Collection<Long> tillIds,
            @Param("since") java.time.Instant since);
}
