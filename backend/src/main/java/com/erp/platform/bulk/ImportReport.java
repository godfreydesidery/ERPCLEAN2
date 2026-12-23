package com.erp.platform.bulk;

import java.util.List;

/**
 * Aggregate outcome of a bulk run — counts plus the per-row detail the UI renders as a preview
 * (VALIDATE) or a result table (COMMIT). {@code notes} are file-level messages (G-52) — for example
 * how an opening trial balance ties to the customer and supplier open items — shown above the rows.
 * {@code atomic} tells the UI the file was handled all-or-nothing: a COMMIT report with errors then
 * means NOTHING was saved.
 */
public record ImportReport(
        String entityKey,
        ImportMode mode,
        int total,
        int created,
        int updated,
        int skipped,
        int errors,
        List<RowOutcome> rows,
        List<String> notes,
        boolean atomic) {

    /** Pre-G-52 shape — no notes, per-row commits. */
    public ImportReport(String entityKey, ImportMode mode, int total, int created, int updated,
                        int skipped, int errors, List<RowOutcome> rows) {
        this(entityKey, mode, total, created, updated, skipped, errors, rows, List.of(), false);
    }

    public static ImportReport from(String entityKey, ImportMode mode, List<RowOutcome> rows) {
        return from(entityKey, mode, rows, List.of(), false);
    }

    public static ImportReport from(String entityKey, ImportMode mode, List<RowOutcome> rows,
                                    List<String> notes, boolean atomic) {
        int created = 0;
        int updated = 0;
        int skipped = 0;
        int errors = 0;
        for (RowOutcome r : rows) {
            switch (r.action()) {
                case CREATE -> created++;
                case UPDATE -> updated++;
                case SKIP -> skipped++;
                case ERROR -> errors++;
            }
        }
        return new ImportReport(entityKey, mode, rows.size(), created, updated, skipped, errors, rows,
                List.copyOf(notes), atomic);
    }
}
