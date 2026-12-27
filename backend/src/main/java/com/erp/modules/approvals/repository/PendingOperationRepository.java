package com.erp.modules.approvals.repository;

import com.erp.modules.approvals.domain.entity.PendingOperation;
import com.erp.modules.approvals.domain.enums.PendingOperationStatus;
import com.erp.modules.approvals.domain.enums.PendingOperationType;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PendingOperationRepository extends JpaRepository<PendingOperation, Long> {

    Optional<PendingOperation> findByCompanyIdAndUid(Long companyId, String uid);

    /** Row-locked, so of two people pressing Post the second waits and then sees the first one's result. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM PendingOperation o WHERE o.companyId = :companyId AND o.uid = :uid")
    Optional<PendingOperation> lockByCompanyIdAndUid(@Param("companyId") Long companyId,
                                                     @Param("uid") String uid);

    /** ScopeGuard resolver. */
    @Query("SELECT o.companyId FROM PendingOperation o WHERE o.uid = :uid")
    Optional<Long> findCompanyIdByUid(@Param("uid") String uid);

    Page<PendingOperation> findByCompanyIdAndDocumentTypeIn(
            Long companyId, Collection<PendingOperationType> types, Pageable pageable);

    Page<PendingOperation> findByCompanyIdAndDocumentTypeInAndStatus(
            Long companyId, Collection<PendingOperationType> types, PendingOperationStatus status,
            Pageable pageable);
}
