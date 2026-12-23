package com.erp.modules.cashbank.domain.dto;

import java.util.List;

/**
 * Result of the one-off cash-book catch-up (G-14): sales (and voids, item returns, late-sale cash
 * moves) whose GL posting was re-posted from Posting Exceptions before the cash book followed the
 * re-post, so the ledger has the journal but the cash book has no row.
 *
 * @param dryRun    true when nothing was written
 * @param found     documents still missing from the cash book (before this run)
 * @param written   run only: documents now in the cash book
 * @param failed    run only: documents that could not be written (untouched; run again)
 * @param truncated more were found than one call handles - run again for the rest
 * @param rows      the documents handled by this call
 */
public record CashBookCatchUpDto(
        boolean dryRun,
        int found,
        int written,
        int failed,
        boolean truncated,
        List<CashBookCatchUpRowDto> rows
) {}
