package com.erp.modules.pharmacy.service;

import com.erp.modules.pharmacy.domain.dto.PatientDto;
import com.erp.modules.pharmacy.domain.dto.PatientHistoryDto;
import com.erp.modules.pharmacy.domain.dto.SavePatientRequestDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface PatientService {

    Page<PatientDto> search(Long companyId, String q, Pageable pageable);

    PatientDto get(String uid);

    PatientDto create(SavePatientRequestDto request);

    PatientDto update(String uid, SavePatientRequestDto request);

    /** Audited every time it is opened. */
    PatientHistoryDto history(String uid);
}
