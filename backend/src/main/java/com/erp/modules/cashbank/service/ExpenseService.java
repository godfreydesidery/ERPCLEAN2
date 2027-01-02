package com.erp.modules.cashbank.service;

import com.erp.modules.cashbank.domain.dto.ExpenseDto;
import com.erp.modules.cashbank.domain.dto.RecordExpenseRequest;
import java.util.List;

/** Expenses in plain words (ADR-0093): a cash or bank entry whose ledger account the system picks. */
public interface ExpenseService {

    ExpenseDto record(RecordExpenseRequest req);

    /**
     * The latest expenses paid from cash or bank, newest first, in the branches the caller may read.
     * A caller without CASH.VIEW sees only those they recorded themselves.
     */
    List<ExpenseDto> recent(Long companyId, int limit);
}
