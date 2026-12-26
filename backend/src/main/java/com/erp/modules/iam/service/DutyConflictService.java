package com.erp.modules.iam.service;

import com.erp.modules.iam.domain.dto.DutyConflictDto;
import java.util.List;

public interface DutyConflictService {

    /**
     * Active users who hold both sides of a {@code DutyConflict} in the company, whichever branches
     * the two sides come from: switching branch takes one click. Root users are left out, since they
     * hold everything.
     */
    List<DutyConflictDto> find(Long companyId);
}
