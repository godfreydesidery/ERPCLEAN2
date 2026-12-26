package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.entity.PosTill;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PosTillRepository extends JpaRepository<PosTill, Long> {

    Optional<PosTill> findByUid(String uid);

    /** Company-scoped by-id read (the tenant-scoping rule forbids a bare findById in services). */
    Optional<PosTill> findByCompanyIdAndId(Long companyId, Long id);

    /** ADR-0074 D-3: a user's mobile till at one branch (unique by ux_pos_tills_mobile_user_branch). */
    Optional<PosTill> findByCompanyIdAndBranchIdAndMobileUserId(Long companyId, Long branchId,
                                                                Long mobileUserId);

    @Query("SELECT t.companyId FROM PosTill t WHERE t.uid = :uid")
    Optional<Long> findCompanyIdByUid(@Param("uid") String uid);

    List<PosTill> findByCompanyIdAndBranchId(Long companyId, Long branchId);

    List<PosTill> findByCompanyId(Long companyId);

    /** At most one per branch (V141 partial unique index). */
    List<PosTill> findByCompanyIdAndBranchIdAndRestaurantOfflineMainTrue(Long companyId,
                                                                         Long branchId);

    /**
     * Company-scoped batch id lookup — used to label a page of POS sessions with their till NAMES in
     * one query instead of one read per row (UAT, 2026-08).
     *
     * <p>Company-scoped rather than a bare {@code findAllById} for the same reason
     * {@code TenantScopingRulesTest} bans bare {@code findById} in services: the result becomes a
     * user-visible label, so filtering in the database means a stray id can never surface another
     * tenant's till name. An empty collection returns no rows.
     */
    List<PosTill> findByCompanyIdAndIdIn(Long companyId, Collection<Long> ids);
}
