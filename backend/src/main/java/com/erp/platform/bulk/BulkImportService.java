package com.erp.platform.bulk;

import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * Orchestrates bulk master-data operations (mass create/update from a spreadsheet): builds the
 * per-entity template, parses an upload, and runs each row through the entity's
 * {@link BulkImportHandler}.
 *
 * <p><b>Validate/commit parity.</b> Both modes execute the SAME handler code (which calls the real
 * module create/update service, so ALL business rules run — not just structural checks). The only
 * difference is the transaction outcome: a COMMIT row runs in the handler's own transaction and
 * commits; a VALIDATE row runs inside a transaction this service always rolls back (via a sentinel),
 * so nothing is persisted but a "0 errors" preview genuinely means the commit will succeed.
 *
 * <p>Each row is its own transaction, so a bad row fails alone and never rolls back the others. The
 * active company comes from {@link RequestContext} — an import always targets the caller's own tenant.
 */
@Service
public class BulkImportService {

    private final Map<String, BulkImportHandler> handlers = new LinkedHashMap<>();
    private final XlsxTemplateWriter templateWriter;
    private final XlsxRowReader rowReader;
    private final TransactionTemplate validateTx;
    private final TransactionTemplate commitTx;

    public BulkImportService(List<BulkImportHandler> handlerList,
                             XlsxTemplateWriter templateWriter,
                             XlsxRowReader rowReader,
                             PlatformTransactionManager transactionManager) {
        handlerList.stream()
                .sorted(Comparator.comparing(BulkImportHandler::displayName))
                .forEach(h -> handlers.put(h.key(), h));
        this.templateWriter = templateWriter;
        this.rowReader = rowReader;
        this.validateTx = new TransactionTemplate(transactionManager);
        this.commitTx = new TransactionTemplate(transactionManager);
    }

    /** The importable entities (key + label + permission) for the picker. */
    public List<EntityDescriptor> entities() {
        List<EntityDescriptor> list = new ArrayList<>();
        Long companyId = currentCompanyIdOrNull();
        handlers.values().forEach(h -> list.add(new EntityDescriptor(h.key(), h.displayName(),
                h.permissionCode(), h.atomic(), safeOptions(h, companyId), h.guidance())));
        return list;
    }

    public BulkImportHandler handler(String key) {
        BulkImportHandler h = handlers.get(key);
        if (h == null) {
            throw new NotFoundException("Unknown import type.");
        }
        return h;
    }

    /** Build the blank XLSX template for {@code key}, scoped to the active company. */
    public byte[] template(String key) {
        BulkImportHandler h = handler(key);
        Long companyId = activeCompanyId();
        return templateWriter.write(h.displayName(), h.columns(companyId));
    }

    /**
     * Build an XLSX pre-filled with {@code key}'s current rows (the download → edit → re-upload
     * round-trip). {@code params} carries optional query parameters to the handler (e.g. a price list).
     */
    public byte[] export(String key, Map<String, String> params) {
        BulkImportHandler h = handler(key);
        Long companyId = activeCompanyId();
        return templateWriter.write(h.displayName(), h.columns(companyId), h.exportRows(companyId, params));
    }

    /** Parse the upload and run every row in {@code mode}, returning the aggregate report. */
    public ImportReport run(String key, MultipartFile file, ImportMode mode) {
        return run(key, file, mode, Map.of());
    }

    /**
     * Parse the upload and run it in {@code mode} with the upload-level {@code params}
     * ({@link ImportOption} values). Master-data handlers commit row by row; an
     * {@link BulkImportHandler#atomic() atomic} handler commits the whole file or nothing (G-52).
     */
    public ImportReport run(String key, MultipartFile file, ImportMode mode, Map<String, String> params) {
        BulkImportHandler h = handler(key);
        Long companyId = activeCompanyId();
        XlsxRowReader.ParsedSheet sheet = parse(file);
        assertSheetMatchesEntity(h, companyId, sheet.headers());
        assertRequiredOptions(h, companyId, params);
        List<ImportRow> rows = sheet.rows();
        if (h instanceof WholeFileImportHandler whole) {
            return runWholeFile(whole, companyId, rows, mode, params);
        }
        if (h.atomic() && mode == ImportMode.COMMIT) {
            return runAtomicRows(h, companyId, rows, params);
        }
        ImportContext ctx = new ImportContext(params);
        List<RowOutcome> outcomes = new ArrayList<>(rows.size());
        for (ImportRow row : rows) {
            outcomes.add(safeProcess(h, companyId, row, mode, ctx));
        }
        return ImportReport.from(key, mode, outcomes, ctx.notes(), h.atomic());
    }

    /**
     * All-or-nothing commit of a row-by-row handler: validate every row first (each in a rolled-back
     * transaction, exactly as the preview does) and stop if any fails; then commit every row in ONE
     * transaction, so a failure that only shows at commit time still rolls the whole file back.
     */
    private ImportReport runAtomicRows(BulkImportHandler h, Long companyId, List<ImportRow> rows,
                                       Map<String, String> params) {
        ImportContext preview = new ImportContext(params);
        List<RowOutcome> checked = new ArrayList<>(rows.size());
        for (ImportRow row : rows) {
            checked.add(safeProcess(h, companyId, row, ImportMode.VALIDATE, preview));
        }
        if (checked.stream().anyMatch(o -> !o.ok())) {
            return ImportReport.from(h.key(), ImportMode.COMMIT, notImported(checked),
                    preview.notes(), true);
        }
        ImportContext ctx = new ImportContext(params);
        List<RowOutcome> done = new ArrayList<>(rows.size());
        try {
            commitTx.executeWithoutResult(status -> {
                for (ImportRow row : rows) {
                    RowOutcome o;
                    try {
                        o = h.process(companyId, row, ImportMode.COMMIT, ctx);
                    } catch (RuntimeException e) {
                        o = RowOutcome.error(row.rowNumber(), userMessage(e));
                    }
                    done.add(o);
                    if (!o.ok()) {
                        throw new AtomicAbort();
                    }
                }
            });
        } catch (RuntimeException abort) {
            return ImportReport.from(h.key(), ImportMode.COMMIT, abortedOutcomes(rows, done),
                    ctx.notes(), true);
        }
        return ImportReport.from(h.key(), ImportMode.COMMIT, done, ctx.notes(), true);
    }

    /**
     * Whole-file handler: one call, one transaction. VALIDATE always rolls back; COMMIT first runs the
     * same check as the preview and then rolls back on any error outcome.
     */
    private ImportReport runWholeFile(WholeFileImportHandler h, Long companyId, List<ImportRow> rows,
                                      ImportMode mode, Map<String, String> params) {
        ImportContext preview = new ImportContext(params);
        List<RowOutcome> checked = wholeFileValidate(h, companyId, rows, preview);
        if (mode == ImportMode.VALIDATE) {
            return ImportReport.from(h.key(), mode, checked, preview.notes(), true);
        }
        if (checked.stream().anyMatch(o -> !o.ok())) {
            return ImportReport.from(h.key(), mode, notImported(checked), preview.notes(), true);
        }
        ImportContext ctx = new ImportContext(params);
        List<RowOutcome> done = new ArrayList<>();
        try {
            commitTx.executeWithoutResult(status -> {
                List<RowOutcome> out;
                try {
                    out = h.processFile(companyId, rows, ImportMode.COMMIT, ctx);
                } catch (RuntimeException e) {
                    out = List.of(RowOutcome.error(0, userMessage(e)));
                }
                done.addAll(out);
                if (out.stream().anyMatch(o -> !o.ok())) {
                    throw new AtomicAbort();
                }
            });
        } catch (RuntimeException abort) {
            List<RowOutcome> failed = done.isEmpty()
                    ? List.of(RowOutcome.error(0, "The file could not be imported. Nothing was saved."))
                    : done;
            return ImportReport.from(h.key(), mode, notImported(failed), ctx.notes(), true);
        }
        return ImportReport.from(h.key(), mode, done, ctx.notes(), true);
    }

    private List<RowOutcome> wholeFileValidate(WholeFileImportHandler h, Long companyId,
                                               List<ImportRow> rows, ImportContext ctx) {
        try {
            validateTx.executeWithoutResult(status ->
                    throwOutcomes(h.processFile(companyId, rows, ImportMode.VALIDATE, ctx)));
            return List.of(); // unreachable — the callback always throws
        } catch (WholeFileValidated v) {
            return v.outcomes;
        } catch (RuntimeException e) {
            return List.of(RowOutcome.error(0, userMessage(e)));
        }
    }

    /** Rows that were fine but not saved because another row (or the file) failed. */
    private static List<RowOutcome> notImported(List<RowOutcome> outcomes) {
        return outcomes.stream()
                .map(o -> o.ok()
                        ? RowOutcome.skip(o.rowNumber(), o.reference(),
                                "Not imported — the file has errors, so nothing was saved.")
                        : o)
                .toList();
    }

    /** The commit stopped at the last row in {@code done}; every other row is reported unsaved. */
    private static List<RowOutcome> abortedOutcomes(List<ImportRow> rows, List<RowOutcome> done) {
        List<RowOutcome> out = new ArrayList<>(notImported(done));
        for (int i = done.size(); i < rows.size(); i++) {
            out.add(RowOutcome.skip(rows.get(i).rowNumber(), null,
                    "Not imported — the file has errors, so nothing was saved."));
        }
        if (done.isEmpty() || done.get(done.size() - 1).ok()) {
            out.add(RowOutcome.error(0, "The file could not be imported. Nothing was saved."));
        }
        return out;
    }

    private void assertRequiredOptions(BulkImportHandler h, Long companyId, Map<String, String> params) {
        for (ImportOption o : safeOptions(h, companyId)) {
            String v = params == null ? null : params.get(o.key());
            if (o.required() && (v == null || v.isBlank())) {
                throw new IllegalArgumentException("Enter \"" + o.label() + "\" before uploading the file.");
            }
        }
    }

    private static List<ImportOption> safeOptions(BulkImportHandler h, Long companyId) {
        List<ImportOption> o = h.options(companyId);
        return o == null ? List.of() : o;
    }

    /**
     * Reject a file whose columns don't belong to the picked entity, ONCE and up front — before any
     * row runs.
     *
     * <p>Without this, a sheet for the wrong entity isn't recognised as such: a missing column reads
     * back as an empty cell ({@link ImportRow#get}), so every row fails its first required field and
     * the operator gets N identical "'Party Type' is required." errors with no hint that the real
     * mistake was leaving the entity picker on its default. The wizard defaults to the first entity
     * alphabetically, so uploading an export straight after a page reload lands exactly here.
     *
     * <p>When the headers match a DIFFERENT registered entity, the message names it — the operator's
     * next click is then obvious.
     */
    private void assertSheetMatchesEntity(BulkImportHandler h, Long companyId, List<String> headers) {
        Set<String> present = headers.stream()
                .filter(s -> !s.isBlank())
                .map(BulkImportService::normalise)
                .collect(Collectors.toSet());

        List<String> missing = requiredHeaders(h, companyId).stream()
                .filter(header -> !present.contains(normalise(header)))
                .toList();
        if (missing.isEmpty()) {
            return;
        }

        String looksLike = handlers.values().stream()
                .filter(other -> !other.key().equals(h.key()))
                .filter(other -> {
                    List<String> req = requiredHeaders(other, companyId);
                    return !req.isEmpty()
                            && req.stream().allMatch(header -> present.contains(normalise(header)));
                })
                .map(BulkImportHandler::displayName)
                .findFirst()
                .orElse(null);

        String lead = "This file doesn't match \"" + h.displayName() + "\" — it has no "
                + quotedList(missing) + " column" + (missing.size() > 1 ? "s" : "") + ".";
        throw new IllegalArgumentException(looksLike != null
                ? lead + " It looks like a \"" + looksLike + "\" file — choose that in step 1 and "
                       + "upload it again."
                : lead + " Download the \"" + h.displayName() + "\" template in step 2 and fill "
                       + "that in.");
    }

    /** The headers a handler cannot import without. Reference columns are read-only, never required. */
    private static List<String> requiredHeaders(BulkImportHandler h, Long companyId) {
        return h.columns(companyId).stream()
                .filter(ColumnSpec::required)
                .map(ColumnSpec::header)
                .toList();
    }

    /** Header matching ignores case and surrounding space — Excel round-trips are not that careful. */
    private static String normalise(String header) {
        return header.trim().toLowerCase(Locale.ROOT);
    }

    private static String quotedList(List<String> headers) {
        return headers.stream().map(s -> "\"" + s + "\"").collect(Collectors.joining(", "));
    }

    private RowOutcome safeProcess(BulkImportHandler h, Long companyId, ImportRow row,
                                   ImportMode mode, ImportContext ctx) {
        try {
            if (mode == ImportMode.COMMIT) {
                return h.process(companyId, row, mode, ctx);
            }
            // VALIDATE: execute the real create/update inside a transaction we always roll back — so
            // every business rule runs but nothing is persisted. The outcome rides out on a sentinel
            // exception, which is also what forces the rollback.
            try {
                validateTx.executeWithoutResult(status ->
                        throwOutcome(h.process(companyId, row, ImportMode.VALIDATE, ctx)));
                return null; // unreachable — the callback always throws
            } catch (ValidationComplete vc) {
                return vc.outcome;
            }
        } catch (RuntimeException e) {
            return RowOutcome.error(row.rowNumber(), userMessage(e));
        }
    }

    private static void throwOutcome(RowOutcome outcome) {
        throw new ValidationComplete(outcome);
    }

    private static void throwOutcomes(List<RowOutcome> outcomes) {
        throw new WholeFileValidated(outcomes);
    }

    private XlsxRowReader.ParsedSheet parse(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("No file was uploaded.");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        try (InputStream in = file.getInputStream()) {
            if (name.toLowerCase(Locale.ROOT).endsWith(".csv")) {
                return CsvRowReader.readSheet(in);
            }
            return rowReader.readSheet(in);
        } catch (IOException e) {
            throw new IllegalArgumentException("The file could not be read.");
        }
    }

    private static Long currentCompanyIdOrNull() {
        RequestContext.Principal p = RequestContext.get();
        return p == null ? null : p.companyId();
    }

    private Long activeCompanyId() {
        RequestContext.Principal p = RequestContext.get();
        if (p == null || p.companyId() == null) {
            throw new IllegalStateException("No active company in context. Select a company and retry.");
        }
        return p.companyId();
    }

    /**
     * Keep per-row messages user-safe (error-message hygiene): surface the message only for the
     * known, message-safe exception types the handlers/services raise; anything unexpected gets a
     * generic message so internal detail never reaches the report.
     */
    private static String userMessage(RuntimeException e) {
        if (e instanceof IllegalArgumentException
                || e instanceof com.erp.platform.common.api.AccountingSetupException
                || e instanceof NotFoundException
                || e instanceof com.erp.platform.common.api.ForbiddenException
                || e instanceof ConflictException) {
            String m = e.getMessage();
            if (m != null && !m.isBlank()) {
                return m;
            }
        }
        return "The row could not be processed. Check the values and try again.";
    }

    /** Control-flow signal: carries a validated row's outcome out of the rolled-back transaction. */
    private static final class ValidationComplete extends RuntimeException {
        final transient RowOutcome outcome;

        ValidationComplete(RowOutcome outcome) {
            super(null, null, false, false); // no message, no stack trace — this is control flow
            this.outcome = outcome;
        }
    }

    /** Whole-file outcome carried out of the always-rolled-back validation transaction. */
    private static final class WholeFileValidated extends RuntimeException {
        final transient List<RowOutcome> outcomes;

        WholeFileValidated(List<RowOutcome> outcomes) {
            super(null, null, false, false);
            this.outcomes = outcomes;
        }
    }

    /** Control-flow signal: an all-or-nothing commit met an error — roll the file back. */
    private static final class AtomicAbort extends RuntimeException {
        AtomicAbort() {
            super(null, null, false, false);
        }
    }

    /**
     * Lightweight descriptor for the entity picker. {@code atomic} = the file is imported whole or
     * not at all; {@code options} = upload-level settings the wizard asks for; {@code guidance} = a
     * short note the wizard shows (G-52).
     */
    public record EntityDescriptor(String key, String label, String permissionCode, boolean atomic,
                                   List<ImportOption> options, String guidance) {

        public EntityDescriptor(String key, String label, String permissionCode) {
            this(key, label, permissionCode, false, List.of(), null);
        }
    }
}
