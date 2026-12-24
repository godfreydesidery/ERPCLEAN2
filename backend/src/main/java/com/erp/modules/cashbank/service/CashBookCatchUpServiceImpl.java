package com.erp.modules.cashbank.service;

import com.erp.modules.cashbank.domain.dto.CashBookCatchUpDto;
import com.erp.modules.cashbank.domain.dto.CashBookCatchUpRowDto;
import com.erp.modules.gl.domain.dto.GlSaleRepostedPayload;
import com.erp.modules.gl.domain.enums.GlPostingFailureKind;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditLog;
import com.erp.platform.audit.AuditOpenItemsQuery;
import com.erp.platform.audit.AuditService;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds the re-posted documents (resolved GL posting exceptions of the sale kinds) that have a
 * journal in the ledger but no cash-book row, and back-fills them through the same
 * {@link CashBookRepostMirroring} the {@code GL.SALE.REPOSTED} handler uses. Reads the exceptions
 * through the platform audit port (the GL module owns them; nothing here touches its tables).
 */
@Service
public class CashBookCatchUpServiceImpl implements CashBookCatchUpService {

    private static final Logger log = LoggerFactory.getLogger(CashBookCatchUpServiceImpl.class);

    /** audit target_type of a GL posting exception (GlPostingFailureRecorder#TARGET_TYPE). */
    private static final String TARGET = "gl_posting_exceptions";
    private static final int PAGE = 200;
    private static final int MAX_PAGES = 50;
    /** Documents written per call; the rest is reported as truncated (run again). */
    static final int MAX_PER_CALL = 200;

    private final AuditOpenItemsQuery openItems;
    private final CashBookJournalMirror mirror;
    private final AuditService audit;
    private final ScopeGuard scopeGuard;
    private final ObjectMapper mapper;

    public CashBookCatchUpServiceImpl(AuditOpenItemsQuery openItems, CashBookJournalMirror mirror,
                                      AuditService audit, ScopeGuard scopeGuard,
                                      ObjectMapper mapper) {
        this.openItems = openItems;
        this.mirror = mirror;
        this.audit = audit;
        this.scopeGuard = scopeGuard;
        this.mapper = mapper;
    }

    /** A re-posted document that may be missing from the cash book. */
    private record Candidate(String mirrorKind, Long branchId, String sourceRef,
                             String documentNumber, String journalUid) {}

    @Override
    @Transactional(readOnly = true)
    public CashBookCatchUpDto dryRun(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        List<CashBookCatchUpRowDto> rows = new ArrayList<>();
        for (Candidate c : candidates(companyId)) {
            int pending = mirror.pendingRows(c.mirrorKind(), companyId, c.sourceRef(),
                    c.journalUid());
            if (pending > 0) {
                rows.add(row(c, pending, CashBookCatchUpRowDto.WILL_WRITE));
            }
        }
        boolean truncated = rows.size() > MAX_PER_CALL;
        return new CashBookCatchUpDto(true, rows.size(), 0, 0, truncated,
                truncated ? List.copyOf(rows.subList(0, MAX_PER_CALL)) : rows);
    }

    @Override
    @Transactional
    public CashBookCatchUpDto run(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        List<CashBookCatchUpRowDto> done = new ArrayList<>();
        int found = 0;
        int written = 0;
        int failed = 0;
        boolean truncated = false;
        for (Candidate c : candidates(companyId)) {
            int pending = mirror.pendingRows(c.mirrorKind(), companyId, c.sourceRef(),
                    c.journalUid());
            if (pending <= 0) {
                continue;
            }
            found++;
            if (done.size() >= MAX_PER_CALL) {
                truncated = true;
                continue;
            }
            int rows;
            try {
                rows = CashBookRepostMirroring.mirror(mirror, c.mirrorKind(), companyId,
                        c.branchId(), c.sourceRef(), c.documentNumber(), c.journalUid());
            } catch (RuntimeException ex) {
                log.warn("Cash-book catch-up: {} {} could not be written: {}", c.mirrorKind(),
                        c.sourceRef(), ex.toString());
                rows = -1;
            }
            if (rows > 0) {
                written++;
                done.add(row(c, rows, CashBookCatchUpRowDto.WRITTEN));
            } else if (rows < 0) {
                failed++;
                done.add(row(c, pending, CashBookCatchUpRowDto.FAILED));
            }
            // rows == 0: a concurrent run or the original handler got there first - nothing to do.
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("found", found);
        detail.put("written", written);
        detail.put("failed", failed);
        detail.put("truncated", truncated);
        audit.recordInScope(AuditEvent.of(AuditActions.CASH_BOOK_CATCH_UP, "cash_transactions")
                .detail(detail), companyId, null);
        return new CashBookCatchUpDto(false, found, written, failed, truncated, done);
    }

    private static CashBookCatchUpRowDto row(Candidate c, int cashRows, String outcome) {
        return new CashBookCatchUpRowDto(c.mirrorKind(), c.documentNumber(), c.sourceRef(),
                c.journalUid(), cashRows, outcome);
    }

    /**
     * Every resolved sale-kind posting exception of the company whose resolution names a journal,
     * once per (mirror, source). Oldest-first order is not needed; the mirror is idempotent.
     */
    private List<Candidate> candidates(Long companyId) {
        List<Candidate> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int p = 0; p < MAX_PAGES; p++) {
            Page<AuditLog> page = openItems.findOpenItems(companyId, TARGET,
                    AuditActions.GL_POSTING_FAILED, AuditActions.GL_POSTING_RESOLVED,
                    null, null, null, true, PageRequest.of(p, PAGE));
            Map<String, AuditLog> resolutions = openItems.findByTargets(companyId, TARGET,
                            AuditActions.GL_POSTING_RESOLVED,
                            page.getContent().stream().map(AuditLog::getTargetUid).toList())
                    .stream().collect(Collectors.toMap(AuditLog::getTargetUid,
                            Function.identity(), (a, b) -> a));
            for (AuditLog failed : page.getContent()) {
                AuditLog resolution = resolutions.get(failed.getTargetUid());
                if (resolution == null) {
                    continue;   // still open: nothing was re-posted
                }
                Candidate c = candidate(failed, resolution);
                if (c != null && seen.add(c.mirrorKind() + "|" + c.sourceRef())) {
                    out.add(c);
                }
            }
            if (!page.hasNext()) {
                break;
            }
        }
        return out;
    }

    private Candidate candidate(AuditLog failed, AuditLog resolution) {
        JsonNode d = parse(failed.getDetail());
        JsonNode r = parse(resolution.getDetail());
        String outcome = text(r, "outcome");
        String journalUid = text(r, "journalEntryUid");
        String sourceRef = text(d, "sourceRef");
        if (journalUid == null || sourceRef == null
                || !("REPOSTED".equals(outcome) || "ALREADY_POSTED".equals(outcome))) {
            return null;
        }
        GlPostingFailureKind kind = enumOrNull(GlPostingFailureKind.class, text(d, "kind"));
        JournalSourceType sourceType = enumOrNull(JournalSourceType.class, text(d, "sourceType"));
        if (kind == null) {
            return null;
        }
        // The same mapping GlPostingExceptionServiceImpl#publishCashBookBackfill applies.
        String mirrorKind = switch (kind) {
            case SALE -> GlSaleRepostedPayload.SALE;
            case SALE_VOID -> GlSaleRepostedPayload.SALE_VOID;
            case SALE_RETURN -> GlSaleRepostedPayload.SALE_RETURN;
            case REVERSAL -> sourceType == JournalSourceType.SALES_REVERSAL
                    ? GlSaleRepostedPayload.SALE_VOID : null;
            case JOURNAL_DRAFT -> sourceType == JournalSourceType.POS_VARIANCE
                    ? GlSaleRepostedPayload.POS_CASH_VARIANCE : null;
            default -> null;
        };
        return mirrorKind == null ? null : new Candidate(mirrorKind, failed.getBranchId(),
                sourceRef, text(d, "documentNumber"), journalUid);
    }

    private JsonNode parse(String json) {
        try {
            return json == null || json.isBlank() ? mapper.createObjectNode() : mapper.readTree(json);
        } catch (Exception ex) {
            return mapper.createObjectNode();
        }
    }

    private static String text(JsonNode node, String key) {
        JsonNode n = node.path(key);
        return n.isMissingNode() || n.isNull() ? null : n.asText();
    }

    private static <E extends Enum<E>> E enumOrNull(Class<E> type, String name) {
        if (name == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
