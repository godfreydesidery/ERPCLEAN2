package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.entity.RestaurantRider;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantRiderRepository extends JpaRepository<RestaurantRider, Long> {

    Optional<RestaurantRider> findByCompanyIdAndUid(Long companyId, String uid);

    List<RestaurantRider> findByCompanyIdAndBranchIdOrderByNameAsc(Long companyId, Long branchId);

    List<RestaurantRider> findByCompanyIdAndIdIn(Long companyId, Collection<Long> ids);
}
