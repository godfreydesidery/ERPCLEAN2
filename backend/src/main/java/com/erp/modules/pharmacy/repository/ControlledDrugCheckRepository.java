package com.erp.modules.pharmacy.repository;

import com.erp.modules.pharmacy.domain.entity.ControlledDrugCheck;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ControlledDrugCheckRepository extends JpaRepository<ControlledDrugCheck, Long> {

    Page<ControlledDrugCheck> findByCompanyIdAndBranchIdOrderByCreatedAtDescIdDesc(
            Long companyId, Long branchId, Pageable pageable);

    Page<ControlledDrugCheck> findByCompanyIdAndBranchIdAndProductIdOrderByCreatedAtDescIdDesc(
            Long companyId, Long branchId, Long productId, Pageable pageable);
}
