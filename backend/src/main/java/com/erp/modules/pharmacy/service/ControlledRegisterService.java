package com.erp.modules.pharmacy.service;

import com.erp.modules.pharmacy.domain.dto.ControlledCheckDto;
import com.erp.modules.pharmacy.domain.dto.ControlledProductDto;
import com.erp.modules.pharmacy.domain.dto.ControlledRegisterDto;
import com.erp.modules.pharmacy.domain.dto.DispenseDto;
import com.erp.modules.pharmacy.domain.dto.SaveControlledCheckRequestDto;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** The register, the balance checks and the dispensing record of the caller's active branch. */
public interface ControlledRegisterService {

    List<ControlledProductDto> products();

    ControlledRegisterDto register(String productUid, LocalDate from, LocalDate to);

    Page<ControlledCheckDto> checks(String productUid, Pageable pageable);

    ControlledCheckDto check(SaveControlledCheckRequestDto request);

    Page<DispenseDto> dispenses(Long companyId, LocalDate from, LocalDate to,
                                boolean withoutPrescription, Pageable pageable);
}
