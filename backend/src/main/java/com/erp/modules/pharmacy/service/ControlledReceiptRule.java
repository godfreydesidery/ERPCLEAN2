package com.erp.modules.pharmacy.service;

import com.erp.modules.pharmacy.domain.enums.MedicineClass;
import com.erp.modules.pharmacy.repository.ProductMedicineRepository;
import com.erp.modules.purchases.service.BatchNumberRequirement;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** A controlled medicine is received with its batch number (ADR-0087). */
@Component
public class ControlledReceiptRule implements BatchNumberRequirement {

    private final ProductMedicineRepository medicines;

    public ControlledReceiptRule(ProductMedicineRepository medicines) {
        this.medicines = medicines;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean requiresBatchNumber(Long companyId, Long productId) {
        return medicines.findByCompanyIdAndProductId(companyId, productId)
                .map(m -> m.getMedicineClass() == MedicineClass.CONTROLLED)
                .orElse(false);
    }
}
