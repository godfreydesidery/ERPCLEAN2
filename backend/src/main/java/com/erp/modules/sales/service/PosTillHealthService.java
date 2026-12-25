package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.PosTillHealthDto;
import java.util.List;

/**
 * The remote sync-health view of a branch's tills (G-54, POS-G32): who is on shift, when each till
 * was last heard from, when it last uploaded offline work and what is still waiting on a manager.
 * Derived from what the server already stores — no heartbeat (see the G-54 DDL proposal).
 */
public interface PosTillHealthService {

    /** Every till of the branch (any status), in the till list's order. */
    List<PosTillHealthDto> listTillHealth(Long companyId, Long branchId);
}
