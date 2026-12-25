package com.erp.modules.cashbank.domain.dto;

/**
 * One re-posted document whose cash-book rows are missing (G-14).
 *
 * @param mirror          SALE, SALE_VOID, SALE_RETURN or POS_CASH_VARIANCE
 * @param documentNumber  human-readable number; nullable
 * @param sourceRef       the invoice / return / session uid the journal was posted under
 * @param journalEntryUid the journal that is in the ledger
 * @param cashRows        cash / bank rows it adds
 * @param outcome         WILL_WRITE (dry run), WRITTEN or FAILED (run)
 */
public record CashBookCatchUpRowDto(
        String mirror,
        String documentNumber,
        String sourceRef,
        String journalEntryUid,
        int cashRows,
        String outcome
) {
    public static final String WILL_WRITE = "WILL_WRITE";
    public static final String WRITTEN = "WRITTEN";
    public static final String FAILED = "FAILED";
}
