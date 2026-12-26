package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.entity.RestaurantTable;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestaurantTableRepository extends JpaRepository<RestaurantTable, Long> {

    Optional<RestaurantTable> findByCompanyIdAndUid(Long companyId, String uid);

    List<RestaurantTable> findByCompanyIdAndBranchIdOrderBySortOrderAscNameAsc(Long companyId,
                                                                              Long branchId);

    boolean existsByBranchIdAndNameIgnoreCase(Long branchId, String name);

    boolean existsByBranchIdAndNameIgnoreCaseAndIdNot(Long branchId, String name, Long id);

    /** Company-scoped batch lookup, so a stray id can never surface another tenant's table name. */
    List<RestaurantTable> findByCompanyIdAndIdIn(Long companyId, Collection<Long> ids);

    /** These tables, locked in id order: two people booking the same table wait for each other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM RestaurantTable t WHERE t.companyId = :companyId AND t.uid IN :uids "
            + "ORDER BY t.id")
    List<RestaurantTable> findByCompanyIdAndUidInForUpdate(@Param("companyId") Long companyId,
                                                           @Param("uids") Collection<String> uids);
}
