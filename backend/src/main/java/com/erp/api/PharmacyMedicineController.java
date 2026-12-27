package com.erp.api;

import com.erp.modules.pharmacy.domain.dto.EqualMedicineDto;
import com.erp.modules.pharmacy.domain.dto.MedicineDto;
import com.erp.modules.pharmacy.domain.dto.PharmacyPolicyDto;
import com.erp.modules.pharmacy.domain.dto.SaveMedicineRequestDto;
import com.erp.modules.pharmacy.service.MedicineService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Medicine details and the company's pharmacy rules (ADR-0087). */
@RestController
@RequestMapping("/api/v1/pharmacy")
public class PharmacyMedicineController {

    private final MedicineService medicines;

    public PharmacyMedicineController(MedicineService medicines) {
        this.medicines = medicines;
    }

    /** Any member: a till must know the rule before it sells. */
    @GetMapping("/policy")
    @PreAuthorize("@perm.hasOrMember('PRODUCT.VIEW')")
    public PharmacyPolicyDto policy(@RequestParam Long companyId) {
        return medicines.policy(companyId);
    }

    @GetMapping("/generic-names")
    @PreAuthorize("@perm.hasOrMember('PRODUCT.VIEW')")
    public List<String> genericNames(@RequestParam Long companyId,
                                     @RequestParam(required = false) String q) {
        return medicines.genericNames(companyId, q);
    }

    @GetMapping("/medicines/product/uid/{productUid}")
    @PreAuthorize("@perm.hasOrMember('PRODUCT.VIEW')")
    public MedicineDto get(@PathVariable String productUid) {
        return medicines.get(productUid);
    }

    @PutMapping("/medicines/product/uid/{productUid}")
    @PreAuthorize("@perm.scoped(#productUid,'product','PHARMACY.MEDICINE.CLASSIFY')")
    public MedicineDto save(@PathVariable String productUid,
                            @Valid @RequestBody SaveMedicineRequestDto request) {
        return medicines.save(productUid, request);
    }

    @GetMapping("/medicines/product/uid/{productUid}/equals")
    @PreAuthorize("@perm.hasOrMember('PRODUCT.VIEW')")
    public List<EqualMedicineDto> equivalents(@PathVariable String productUid) {
        return medicines.equivalents(productUid);
    }
}
