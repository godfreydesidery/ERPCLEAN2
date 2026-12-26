package com.erp.modules.gl.service;

import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDto;

/**
 * The single GL posting engine that both manual and automatic posting paths go through
 * (ADR-0013 D-3, gl.md §3.2). Validates and writes; correction is a reversing entry (BR-GL-02).
 */
public interface GLPostingService {

    /**
     * Validates the draft and writes the batch + entry + lines atomically (BR-GL-01/03/04/05/06).
     * Rejects if: fewer than 2 lines, unbalanced, closed/missing period, inactive or cross-company
     * account, wrong currency. Nothing partial is written on rejection.
     *
     * @return the posted entry DTO
     */
    JournalEntryDto post(JournalEntryDraft draft);

    /** The checks {@link #post} makes, without posting: throws what it would throw. */
    void validate(JournalEntryDraft draft);

    /**
     * Posts a reversing entry for the given original entry uid (BR-GL-11, ADR-0013 D-3).
     * Swaps debit/credit of every line; sets reversal_of_id; posts into the current open period
     * unless overridden via the draft. Balanced by construction.
     *
     * @param originalEntryUid the uid of the entry to reverse
     * @param reversalDate     the business date for the reversing entry
     * @param sourceType       SALES_REVERSAL or MANUAL (for a manual correction)
     * @param sourceRef        the source doc ref (e.g. invoice uid for void)
     * @param postedBy         NULL for SYSTEM auto-poster
     * @return the posted reversal entry DTO
     */
    JournalEntryDto postReversal(String originalEntryUid, java.time.LocalDate reversalDate,
                                  com.erp.modules.gl.domain.enums.JournalSourceType sourceType,
                                  String sourceRef, Long postedBy);

    /**
     * Posts a reversing entry with an optional audit reason (issue #30).
     * The reason is appended to the reversing entry's description for the audit trail.
     * Delegates to {@link #postReversal(String, java.time.LocalDate,
     * com.erp.modules.gl.domain.enums.JournalSourceType, String, Long)} when reason is blank.
     *
     * @param reason free-text reversal reason; null/blank → default description only
     */
    JournalEntryDto postReversal(String originalEntryUid, java.time.LocalDate reversalDate,
                                  com.erp.modules.gl.domain.enums.JournalSourceType sourceType,
                                  String sourceRef, Long postedBy, String reason);

    /**
     * Uids of the entries posted for a source document that are still live — not reversed and not
     * themselves a reversal — oldest first. Lets the owning module replace a derived posting (for
     * example a credit/debit note's realized-FX plug on reapply) by reversing it with
     * {@link #postReversal} and posting afresh, never by editing it (posting tables are
     * append-only). Read-only; company-scoped.
     */
    java.util.List<String> findLiveEntryUids(Long companyId,
                                             com.erp.modules.gl.domain.enums.JournalSourceType sourceType,
                                             String sourceRef);

    /**
     * Idempotency-by-source lookup for the REQUIRES_NEW "safe" posters: the oldest live (not
     * reversed, not itself a reversal) entry already posted for this (company, source type, source
     * ref), with its lines. A safe poster that finds one treats the document as already posted -
     * it posts nothing and records no posting exception - so a re-run of an outbox dispatch whose
     * own transaction rolled back (while the poster's separate transaction committed) is harmless.
     * Read-only; company-scoped.
     */
    java.util.Optional<JournalEntryDto> findLiveEntry(Long companyId,
            com.erp.modules.gl.domain.enums.JournalSourceType sourceType, String sourceRef);
}
