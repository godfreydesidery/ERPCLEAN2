package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.entity.PosOfflineReview;
import com.erp.modules.sales.domain.enums.OfflineReviewKind;
import com.erp.modules.sales.domain.enums.OfflineReviewStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PosOfflineReviewRepository extends JpaRepository<PosOfflineReview, Long> {

    Optional<PosOfflineReview> findByUid(String uid);

    Page<PosOfflineReview> findByCompanyIdAndBranchIdAndStatusOrderByCreatedAtDesc(
            Long companyId, Long branchId, OfflineReviewStatus status, Pageable pageable);

    List<PosOfflineReview> findBySalesInvoiceId(Long salesInvoiceId);

    /** The branch's items of one kind still waiting (ADR-0085 D-7: held restaurant payments). */
    List<PosOfflineReview> findByCompanyIdAndBranchIdAndKindAndStatus(
            Long companyId, Long branchId,
            com.erp.modules.sales.domain.enums.OfflineReviewKind kind,
            com.erp.modules.sales.domain.enums.OfflineReviewStatus status);

    /** A HELD sale is kept once per offline number, so a repeated sync does not list it twice. */
    boolean existsByCompanyIdAndOfflineNumberAndKind(Long companyId, String offlineNumber,
                                                     OfflineReviewKind kind);

    /** Review rows of a company in a status and kind — the period-close pre-check. */
    long countByCompanyIdAndStatusAndKind(Long companyId, OfflineReviewStatus status,
                                          OfflineReviewKind kind);

    /** Per till and kind: how many review items are still OPEN (the till health view, G-54). */
    interface TillReviewCount {
        Long getTillId();

        OfflineReviewKind getKind();

        long getTotal();
    }

    @Query("""
            SELECT r.posTillId AS tillId, r.kind AS kind, COUNT(r) AS total
            FROM PosOfflineReview r
            WHERE r.companyId = :companyId AND r.posTillId IN :tillIds
              AND r.status = com.erp.modules.sales.domain.enums.OfflineReviewStatus.OPEN
            GROUP BY r.posTillId, r.kind
            """)
    List<TillReviewCount> countOpenByCompanyIdAndTillIds(
            @Param("companyId") Long companyId, @Param("tillIds") Collection<Long> tillIds);
}
