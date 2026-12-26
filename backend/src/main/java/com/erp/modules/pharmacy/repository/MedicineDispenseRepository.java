package com.erp.modules.pharmacy.repository;

import com.erp.modules.pharmacy.domain.entity.MedicineDispense;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MedicineDispenseRepository extends JpaRepository<MedicineDispense, Long> {

    List<MedicineDispense> findByCompanyIdAndPrescriptionLineIdIn(Long companyId,
                                                                  Collection<Long> lineIds);

    List<MedicineDispense> findByCompanyIdAndSourceUidOrderById(Long companyId, String sourceUid);

    List<MedicineDispense> findByCompanyIdAndSalesInvoiceLineIdInOrderById(Long companyId,
                                                                           Collection<Long> ids);

    boolean existsByCompanyIdAndPrescriptionLineIdIn(Long companyId, Collection<Long> lineIds);
}
