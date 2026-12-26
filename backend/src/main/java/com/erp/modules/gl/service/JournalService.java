package com.erp.modules.gl.service;

import com.erp.modules.approvals.domain.dto.PendingOperationDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.dto.PostJournalRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface JournalService {

    /**
     * Post a manual balanced journal entry (FR-GL-06, GL.POST). Refused when the company's approval
     * policy covers it (ADR-0084 B-1); so is {@link #postManualReversal}.
     */
    JournalEntryDto postManual(PostJournalRequest req);

    /**
     * {@link #postManual} once approved: the same checks and posting without the approval gate. Only
     * for {@code ManualJournalHandler} - never call it from a controller.
     */
    JournalEntryDto postManualApproved(PostJournalRequest req);

    /** Checks the journal and says what it comes to, without posting. */
    PendingOperationDraft<PostJournalRequest> previewManual(PostJournalRequest req);

    JournalEntryDto getByUid(String uid);

    Page<JournalEntryDto> list(Long companyId, Pageable pageable);

    /**
     * The journal list with optional filters (ACC-19): posting-date range, source type, account and
     * free text. Each row carries the source document's number when it can be read
     * ({@link JournalEntryDto#documentRef()}). Empty criteria behave exactly like {@link #list}.
     */
    Page<JournalEntryDto> search(Long companyId,
                                 com.erp.modules.gl.domain.dto.JournalSearchCriteria criteria,
                                 Pageable pageable);

    /**
     * Post a manual reversing entry for the given original entry uid (BR-GL-11).
     *
     * @param originalEntryUid the uid of the journal entry to reverse
     * @param reversalDate     the business date for the reversing entry; defaults to today if null
     * @param reason           optional free-text reason; incorporated into the reversing entry's
     *                         description for audit purposes
     */
    JournalEntryDto postManualReversal(String originalEntryUid, java.time.LocalDate reversalDate,
                                       String reason);

    /**
     * A posted entry by its source document, inside {@code companyId} (ARC-08): how the cash book
     * finds the sale / sale-reversal journal it mirrors. Empty when the source has no such entry.
     * Company-scoped by construction — never a bare id lookup.
     */
    java.util.Optional<JournalEntryDto> findPostedBySource(
            Long companyId, com.erp.modules.gl.domain.enums.JournalSourceType sourceType,
            String sourceRef);

    /** A posted entry by its uid, inside {@code companyId} (ARC-08). Empty when not found there. */
    java.util.Optional<JournalEntryDto> findPostedByUid(Long companyId, String uid);
}
