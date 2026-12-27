package com.erp.modules.stock.repository;

import com.erp.modules.stock.domain.entity.KitchenBatch;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface KitchenBatchRepository extends JpaRepository<KitchenBatch, Long> {

    /** Locked, so a batch cannot be reversed twice at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<KitchenBatch> findByCompanyIdAndUid(Long companyId, String uid);

    Optional<KitchenBatch> findByCompanyIdAndIdempotencyKey(Long companyId, String idempotencyKey);
}
