package com.erp.modules.gl.service;

import com.erp.modules.gl.domain.enums.JournalSourceType;

/**
 * Closes GL posting exceptions whose posting turned out not to be needed any more, without
 * posting anything (ADR-0076 / G-15: a late offline sale's cash reclass that was still waiting
 * in Posting Exceptions when the sale was voided). Kept apart from {@link GlPostingExceptionService}
 * so a sales-side caller does not create a service cycle with the exception service's own
 * dependency on the sales module.
 */
public interface GlPostingExceptionDismissalService {

    /** Outcome recorded on the closing {@code GL.POSTING.RESOLVED} row. */
    String NOT_NEEDED = "NOT_NEEDED";

    /**
     * Closes every OPEN exception recorded for ({@code sourceType}, {@code sourceRef}) as
     * {@link #NOT_NEEDED} - appends an audit row carrying {@code note}; the failure row is never
     * edited and no journal is posted. Idempotent: already-closed exceptions are skipped.
     *
     * @param note user-safe explanation shown on the Posting Exceptions screen
     * @return how many exceptions were closed
     */
    int dismissOpenBySource(Long companyId, JournalSourceType sourceType, String sourceRef,
                            String note);

    /**
     * Closes ONE open exception as {@link #NOT_NEEDED} (same rules as above). Used where several
     * exceptions share a source ref but only this one is moot, e.g. an uncosted-issue catch-up
     * next to a sale-COGS reversal on the same invoice.
     *
     * @return true when it was open and is now closed
     */
    boolean dismissOne(Long companyId, String exceptionUid, String note);
}
