package com.erp.modules.cashbank.service;

import com.erp.modules.cashbank.domain.dto.CashBookCatchUpDto;

/**
 * One-off catch-up of the cash book for documents re-posted from GL Posting Exceptions before the
 * cash book followed a re-post (G-14): the ledger has the journal, the cash book has no row.
 * Company-scoped; the caller needs GL.POST (checked at the endpoint). Idempotent: a document that
 * already has its cash-book rows is skipped, so running it twice writes nothing the second time.
 */
public interface CashBookCatchUpService {

    /** Lists the documents that would be written; writes nothing. */
    CashBookCatchUpDto dryRun(Long companyId);

    /** Writes the missing rows with the same logic as the outbox handler; audited. */
    CashBookCatchUpDto run(Long companyId);
}
