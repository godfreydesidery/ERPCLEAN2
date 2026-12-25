package com.erp.modules.hr.service;

import com.erp.modules.hr.domain.dto.ContractDto;
import com.erp.modules.hr.domain.dto.CreateContractRequest;
import com.erp.modules.hr.domain.dto.TerminateContractRequest;
import java.util.List;

public interface ContractService {

    ContractDto create(CreateContractRequest req);

    ContractDto getByUid(String uid);

    List<ContractDto> listByEmployee(Long companyId, Long employeeId);

    void terminate(String uid);

    /** G-39: terminate on a given last working day, with an optional reason. */
    void terminate(String uid, TerminateContractRequest req);
}
