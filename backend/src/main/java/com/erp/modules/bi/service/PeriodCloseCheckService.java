package com.erp.modules.bi.service;

import com.erp.modules.bi.domain.dto.PeriodCloseCheckDto;

/**
 * Period-close pre-check (G-32 / INT-G26 / F-05): what may still be missing from a fiscal period's
 * books before it is closed. Read-only, advisory — closing stays allowed whatever it reports.
 */
public interface PeriodCloseCheckService {

    PeriodCloseCheckDto check(String periodUid);
}
