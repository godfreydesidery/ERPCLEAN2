package com.erp.modules.pharmacy.service;

import com.erp.modules.pharmacy.domain.dto.EqualMedicineDto;
import com.erp.modules.pharmacy.domain.dto.MedicineDto;
import com.erp.modules.pharmacy.domain.dto.PharmacyPolicyDto;
import com.erp.modules.pharmacy.domain.dto.SaveMedicineRequestDto;
import com.erp.modules.products.domain.dto.ProductDto;
import java.util.List;

/** Medicine details, generic-name search and the company's pharmacy rules (ADR-0087). */
public interface MedicineService {

    PharmacyPolicyDto policy(Long companyId);

    MedicineDto get(String productUid);

    MedicineDto save(String productUid, SaveMedicineRequestDto request);

    /** Other products with the same generic name, strength, form and base unit. */
    List<EqualMedicineDto> equivalents(String productUid);

    List<String> genericNames(Long companyId, String q);

    /** The products whose generic name contains {@code q}; empty for a blank one. */
    List<Long> productIdsByGeneric(Long companyId, String q);

    List<ProductDto> withMedicine(Long companyId, List<ProductDto> products);
}
