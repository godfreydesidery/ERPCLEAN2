package com.erp.modules.pharmacy.service;

import com.erp.modules.pharmacy.domain.dto.PrescriptionDto;
import com.erp.modules.pharmacy.domain.dto.SavePrescriptionRequestDto;
import com.erp.modules.pharmacy.domain.entity.Prescription;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface PrescriptionService {

    Page<PrescriptionDto> search(Long companyId, String patientUid, String q, Pageable pageable);

    PrescriptionDto get(String uid);

    PrescriptionDto create(SavePrescriptionRequestDto request);

    /** Refused once anything has been supplied from it. */
    PrescriptionDto update(String uid, SavePrescriptionRequestDto request);

    PrescriptionDto cancel(String uid, String reason);

    /** Prescriptions of one company with what is left of each line. */
    List<PrescriptionDto> describe(Long companyId, List<Prescription> prescriptions);
}
