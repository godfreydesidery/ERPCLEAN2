package com.erp.modules.pharmacy.service;

import com.erp.modules.pharmacy.domain.entity.ProductMedicine;
import com.erp.modules.pharmacy.repository.ProductMedicineRepository;
import com.erp.modules.products.domain.dto.ProductMedicineInfoDto;
import com.erp.modules.products.service.ProductMedicineSource;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Medicine details for the product module's answers; products has already scope-checked them. */
@Component
public class ProductMedicineReader implements ProductMedicineSource {

    private final ProductMedicineRepository medicines;

    public ProductMedicineReader(ProductMedicineRepository medicines) {
        this.medicines = medicines;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, ProductMedicineInfoDto> medicinesOf(Long companyId,
                                                         Collection<Long> productIds) {
        return medicines.findByCompanyIdAndProductIdIn(companyId, productIds).stream()
                .collect(Collectors.toMap(ProductMedicine::getProductId,
                        m -> new ProductMedicineInfoDto(m.getGenericName(), m.getStrength(),
                                m.getDosageForm(), m.getMedicineClass())));
    }
}
