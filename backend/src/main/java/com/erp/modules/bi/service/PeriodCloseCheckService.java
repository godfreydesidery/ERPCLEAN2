package com.erp.modules.bi.service;

import com.erp.modules.bi.domain.dto.PeriodCloseCheckDto;
import com.erp.modules.gl.domain.dto.ClosePeriodRequest;
import com.erp.modules.gl.domain.dto.FiscalPeriodDto;

/**
 * Period-close pre-check (G-32 / INT-G26 / F-05): what may still be missing from a fiscal period's
 * books before it is closed, and the close that enforces it.
 */
public interface PeriodCloseCheckService {

    /** The checklist itself. Read-only. */
    PeriodCloseCheckDto check(String periodUid);

    /**
     * Closes the period behind the checklist (owner ruling 2026-12-23). Runs {@link #check} first:
     * any WARNING refuses the close unless {@code request} says "Close anyway" and gives a reason.
     * An override is audited with the reason and the warnings present at that moment.
     */
    FiscalPeriodDto closeWithChecks(String periodUid, ClosePeriodRequest request);
}
