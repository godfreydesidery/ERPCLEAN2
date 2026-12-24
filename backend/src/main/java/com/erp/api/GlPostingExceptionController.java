package com.erp.api;

import com.erp.modules.cashbank.domain.dto.CashBookCatchUpDto;
import com.erp.modules.cashbank.service.CashBookCatchUpService;
import com.erp.modules.gl.domain.dto.GlPostingExceptionDto;
import com.erp.modules.gl.domain.dto.GlPostingRepostRequest;
import com.erp.modules.gl.domain.dto.GlPostingRepostResultDto;
import com.erp.modules.gl.domain.dto.GlSalesTieOutDto;
import com.erp.modules.gl.service.GlPostingExceptionService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import com.erp.platform.events.StuckDomainEventDto;
import com.erp.platform.events.StuckDomainEventService;
import com.erp.platform.events.StuckDomainEventSummaryDto;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * GL posting exceptions (ACC-02): automatic postings (sales, COGS, goods receipts, reversals…) that
 * failed and were swallowed so the business document could stand. Listing needs GL.VIEW;
 * re-posting writes a journal, so it needs GL.POST — the same codes as the journal screens. The
 * service scopes both to the company (assertCanActIn) and finds the exception company-scoped.
 */
@RestController
@RequestMapping("/api/v1/gl/posting-exceptions")
public class GlPostingExceptionController {

    private final GlPostingExceptionService service;
    private final StuckDomainEventService stuckEvents;
    private final CashBookCatchUpService cashBookCatchUp;

    public GlPostingExceptionController(GlPostingExceptionService service,
                                        StuckDomainEventService stuckEvents,
                                        CashBookCatchUpService cashBookCatchUp) {
        this.service         = service;
        this.stuckEvents     = stuckEvents;
        this.cashBookCatchUp = cashBookCatchUp;
    }

    /**
     * Cross-module events of the company that could not be delivered (INT-G01): parked FAILED
     * after the retry cap and, with {@code includeRetrying}, PENDING ones that already failed.
     * Read-only (the replay is its own GL.POST endpoint below). Same gate as this page (GL.VIEW).
     */
    @GetMapping("/failed-events")
    @PreAuthorize("@perm.has('GL.VIEW')")
    public ApiResponse<List<StuckDomainEventDto>> failedEvents(
            @RequestParam Long companyId,
            @RequestParam(defaultValue = "false") boolean includeRetrying,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<StuckDomainEventDto> result = stuckEvents.list(companyId, includeRetrying, page, size);
        return ApiResponse.ok(result.getContent(), PageMeta.from(result));
    }

    /**
     * Puts one FAILED event of the company back in the queue (INT-G01): the dispatcher delivers it
     * again with a fresh retry budget. Audited. GL.POST — the same code as re-posting an exception,
     * since a replay typically posts the stock, ledger or receivables work that was missing. 409
     * when the event is not FAILED (already delivered, or already queued).
     */
    @PostMapping("/failed-events/uid/{uid}/replay")
    @PreAuthorize("@perm.has('GL.POST')")
    public StuckDomainEventDto replayFailedEvent(@PathVariable String uid,
                                                 @RequestParam Long companyId) {
        return stuckEvents.replay(companyId, uid);
    }

    /**
     * One-off cash-book catch-up, dry run (G-14): sales, voids, item returns and late-sale cash
     * moves that were re-posted from this screen before the cash book followed a re-post, so the
     * ledger has the journal but the cash book has no row. Writes nothing. GL.POST, the code of the
     * action it previews; company-scoped.
     */
    @GetMapping("/cash-book-catch-up")
    @PreAuthorize("@perm.has('GL.POST')")
    public CashBookCatchUpDto cashBookCatchUpPreview(@RequestParam Long companyId) {
        return cashBookCatchUp.dryRun(companyId);
    }

    /**
     * Writes the cash-book rows the dry run lists, with the same logic as the re-post back-fill.
     * Idempotent (a document already in the cash book is skipped) and audited. GL.POST.
     */
    @PostMapping("/cash-book-catch-up")
    @PreAuthorize("@perm.has('GL.POST')")
    public CashBookCatchUpDto cashBookCatchUpRun(@RequestParam Long companyId) {
        return cashBookCatchUp.run(companyId);
    }

    /** How many of the company's events are FAILED / still retrying (INT-G01). GL.VIEW. */
    @GetMapping("/failed-events/summary")
    @PreAuthorize("@perm.has('GL.VIEW')")
    public StuckDomainEventSummaryDto failedEventsSummary(@RequestParam Long companyId) {
        return stuckEvents.summary(companyId);
    }

    /**
     * Posting exceptions of a company, newest first. {@code from}/{@code to} filter on the posting
     * date that was attempted; {@code includeResolved=false} (default) lists only open ones.
     */
    @GetMapping
    @PreAuthorize("@perm.has('GL.VIEW')")
    public ApiResponse<List<GlPostingExceptionDto>> list(
            @RequestParam Long companyId,
            @RequestParam(required = false) String sourceType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate to,
            @RequestParam(defaultValue = "false") boolean includeResolved,
            Pageable pageable) {
        Page<GlPostingExceptionDto> page =
                service.list(companyId, sourceType, from, to, includeResolved, pageable);
        return ApiResponse.ok(page.getContent(), PageMeta.from(page));
    }

    /**
     * Sales-vs-GL revenue and VAT tie-out for a date range (defaults to the current month).
     * GL.VIEW only: it discloses two aggregate totals per side, nothing per document.
     */
    @GetMapping("/sales-tie-out")
    @PreAuthorize("@perm.has('GL.VIEW')")
    public GlSalesTieOutDto salesTieOut(
            @RequestParam Long companyId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate to) {
        return service.salesTieOut(companyId, from, to);
    }

    /**
     * Re-posts one exception through the poster that failed, exactly once. Body optional:
     * {@code postingDate} posts on another date when the original period is closed for good.
     */
    @PostMapping("/uid/{uid}/repost")
    @PreAuthorize("@perm.has('GL.POST')")
    public GlPostingRepostResultDto repost(@PathVariable String uid,
                                           @RequestParam Long companyId,
                                           @RequestBody(required = false)
                                           GlPostingRepostRequest body) {
        return service.repost(companyId, uid, body != null ? body.postingDate() : null);
    }
}
