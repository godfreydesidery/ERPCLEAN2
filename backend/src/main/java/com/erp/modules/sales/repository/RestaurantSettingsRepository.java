package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.entity.RestaurantSettings;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantSettingsRepository extends JpaRepository<RestaurantSettings, Long> {

    Optional<RestaurantSettings> findByCompanyIdAndBranchId(Long companyId, Long branchId);
}
