package com.erp.modules.reporting.service;

import com.erp.modules.reporting.domain.dto.SetupCheckItemDto;
import com.erp.modules.reporting.domain.dto.TenantHealthDto;
import java.util.List;

/** What is still missing or wrong in a company's set-up (ADR-0094). Reads only. */
public interface SetupCheckService {

    /** The open items of one company that the caller may put right. Empty = all set up. */
    List<SetupCheckItemDto> check(Long companyId);

    /** Every tenant at a glance. Platform operator only. */
    List<TenantHealthDto> tenants();
}
