package com.erp.modules.stock.repository;

import com.erp.modules.stock.domain.entity.StockWriteOff;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface StockWriteOffRepository extends JpaRepository<StockWriteOff, Long> {

    /** Locked, so two people cannot act on the same document at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StockWriteOff> findByCompanyIdAndUid(Long companyId, String uid);
}
