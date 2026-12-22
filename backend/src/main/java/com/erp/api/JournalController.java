package com.erp.api;

import static com.erp.api.ExportLetterhead.fmtAmt;
import static com.erp.api.ExportLetterhead.fmtAmtOrBlank;
import static com.erp.api.ExportLetterhead.nullToEmpty;

import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.dto.JournalLineDto;
import com.erp.modules.gl.domain.dto.JournalSearchCriteria;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import com.erp.modules.gl.domain.dto.PostJournalRequest;
import com.erp.modules.gl.domain.dto.ReversalRequest;
import com.erp.modules.gl.service.JournalService;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Manual journal entry controller (ADR-0013, FR-GL-06/11).
 * Permission codes seeded in V10__general_ledger.sql: GL.VIEW, GL.POST.
 */
@RestController
@RequestMapping("/api/v1/gl/journals")
public class JournalController {

    /** Journals fetched per round trip while building the day book. */
    static final int DAY_BOOK_PAGE_SIZE = 500;
    /** More than this in one file is a range nobody reads; the caller is asked to narrow it. */
    static final int DAY_BOOK_MAX_ENTRIES = 10_000;

    private final JournalService service;
    private final TabularExporter exporter;
    private final ExportLetterhead letterhead;

    public JournalController(JournalService service, TabularExporter exporter,
                             ExportLetterhead letterhead) {
        this.service    = service;
        this.exporter   = exporter;
        this.letterhead = letterhead;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#req.companyUid,'company','GL.POST')")
    public JournalEntryDto post(@Valid @RequestBody PostJournalRequest req) {
        return service.postManual(req);
    }

    @GetMapping("/uid/{uid}")
    @PreAuthorize("@perm.scoped(#uid,'journalentry','GL.VIEW')")
    public JournalEntryDto getByUid(@PathVariable String uid) {
        return service.getByUid(uid);
    }

    /**
     * Journal list. All filters are optional (ACC-19): posting-date range, source type, an account
     * (journals with a line on it) and free text over description, batch number, refs and line
     * memos. Rows carry {@code documentRef}, the source document's number when it can be read.
     */
    @GetMapping
    @PreAuthorize("@perm.has('GL.VIEW')")
    public ApiResponse<List<JournalEntryDto>> list(
            @RequestParam Long companyId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate to,
            @RequestParam(required = false) JournalSourceType sourceType,
            @RequestParam(required = false) String accountUid,
            @RequestParam(required = false) String q,
            Pageable pageable) {
        Page<JournalEntryDto> page = service.search(companyId,
                new JournalSearchCriteria(from, to, sourceType, accountUid, q), pageable);
        return ApiResponse.ok(page.getContent(), PageMeta.from(page));
    }

    /**
     * The journal day book as a file (F-37): every journal in a posting-date range with all of its
     * lines, oldest first — Excel (default), CSV or PDF. Takes the same optional filters as the
     * list. Read-only; gated like every export: the screen's own GL.VIEW plus REPORT.EXPORT.
     */
    @GetMapping("/export")
    @PreAuthorize("@perm.has('GL.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportDayBook(
            @RequestParam Long companyId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) JournalSourceType sourceType,
            @RequestParam(required = false) String accountUid,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "XLSX") ExportFormat format) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("The end date must be on or after the start date.");
        }
        JournalSearchCriteria criteria = new JournalSearchCriteria(from, to, sourceType, accountUid, q);
        Sort oldestFirst = Sort.by(Sort.Order.asc("postingDate"), Sort.Order.asc("id"));
        List<JournalEntryDto> entries = new ArrayList<>();
        Page<JournalEntryDto> page;
        int pageNo = 0;
        do {
            page = service.search(companyId, criteria,
                    PageRequest.of(pageNo++, DAY_BOOK_PAGE_SIZE, oldestFirst));
            if (page.getTotalElements() > DAY_BOOK_MAX_ENTRIES) {
                throw new IllegalArgumentException("This range holds more than "
                        + String.format("%,d", DAY_BOOK_MAX_ENTRIES)
                        + " journals. Choose a shorter date range and export again.");
            }
            entries.addAll(page.getContent());
        } while (page.hasNext());

        ExportLetterhead.Letterhead head = letterhead.forCompany(companyId);
        return ExportLetterhead.download(exporter.export(
                flattenDayBook(entries, from, to, head, letterhead.now(companyId)), format));
    }

    /**
     * One row per journal LINE, the entry's date / number / source / document repeated on each so
     * the sheet filters and pivots cleanly. Totals row = the range's total debits and credits.
     */
    static TabularRenderModel flattenDayBook(List<JournalEntryDto> entries, LocalDate from,
                                             LocalDate to, ExportLetterhead.Letterhead head,
                                             ZonedDateTime now) {
        List<Column> columns = List.of(
                new Column("Date", Align.LEFT),
                new Column("Journal No", Align.LEFT),
                new Column("Source", Align.LEFT),
                new Column("Document", Align.LEFT),
                new Column("Description", Align.LEFT),
                new Column("Account Code", Align.LEFT),
                new Column("Account Name", Align.LEFT),
                new Column("Line Memo", Align.LEFT),
                new Column("Debit", Align.RIGHT),
                new Column("Credit", Align.RIGHT));
        List<List<String>> rows = new ArrayList<>();
        BigDecimal debits = BigDecimal.ZERO;
        BigDecimal credits = BigDecimal.ZERO;
        for (JournalEntryDto e : entries) {
            String date = e.postingDate() != null ? e.postingDate().toString() : "";
            String source = e.sourceType() != null ? e.sourceType().name() : "";
            String document = e.documentRef() != null ? e.documentRef() : nullToEmpty(e.sourceRef());
            List<JournalLineDto> lines = e.lines() != null ? e.lines() : List.of();
            for (JournalLineDto l : lines) {
                rows.add(List.of(date, nullToEmpty(e.batchNumber()), source, document,
                        nullToEmpty(e.description()), nullToEmpty(l.accountCode()),
                        nullToEmpty(l.accountName()), nullToEmpty(l.lineMemo()),
                        fmtAmtOrBlank(l.debitAmount()), fmtAmtOrBlank(l.creditAmount())));
                debits = debits.add(l.debitAmount() != null ? l.debitAmount() : BigDecimal.ZERO);
                credits = credits.add(l.creditAmount() != null ? l.creditAmount() : BigDecimal.ZERO);
            }
        }
        List<String> header = new ArrayList<>(ExportLetterhead.companyLines(
                head != null ? head.company() : null));
        header.add("Period: " + from + " to " + to);
        header.add("Journals: " + entries.size());
        List<String> totals = List.of("", "", "", "", "", "", "TOTAL", "",
                fmtAmt(debits), fmtAmt(credits));
        return new TabularRenderModel("Journal Day Book", header,
                ExportLetterhead.generatedAt(now), columns, rows, totals,
                List.of(ExportLetterhead.printFootprint(head != null ? head.company() : null, now)),
                head != null ? head.logoDataUri() : null);
    }

    /**
     * Post a reversing entry for a given journal entry uid (BR-GL-11, issue #30).
     *
     * <p>Accepts an optional JSON body with {@code reversalDate} (business date for the reversing
     * entry; defaults to today if absent) and {@code reason} (audit-trail text appended to the
     * reversing entry's description). Body may be omitted entirely for backwards compatibility.
     */
    @PostMapping("/uid/{uid}/reverse")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#uid,'journalentry','GL.POST')")
    public JournalEntryDto reverse(
            @PathVariable String uid,
            @RequestBody(required = false) ReversalRequest body) {
        java.time.LocalDate reversalDate = body != null ? body.reversalDate() : null;
        String reason = body != null ? body.reason() : null;
        return service.postManualReversal(uid, reversalDate, reason);
    }
}
