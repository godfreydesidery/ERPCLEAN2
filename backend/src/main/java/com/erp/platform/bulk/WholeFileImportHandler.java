package com.erp.platform.bulk;

import java.util.List;

/**
 * A {@link BulkImportHandler} whose rows only make sense together (G-52) — an opening trial balance
 * is one journal, so a single row can neither be validated nor booked on its own. The framework hands
 * the handler every row at once and runs the call in ONE transaction: in
 * {@link ImportMode#VALIDATE} that transaction is always rolled back; in {@link ImportMode#COMMIT} it
 * is rolled back as soon as any outcome is an error, so a file is imported whole or not at all.
 *
 * <p>Return one outcome per row (in row order). A problem that belongs to the file rather than to a
 * row — "the debits and credits differ by 1,000" — is reported as an error outcome with row number
 * {@code 0}; the wizard shows it as a file-level message. Throwing a user-safe
 * {@link IllegalArgumentException} is also fine: it becomes such a file-level error.
 */
public interface WholeFileImportHandler extends BulkImportHandler {

    List<RowOutcome> processFile(Long companyId, List<ImportRow> rows, ImportMode mode, ImportContext ctx);

    /** Whole-file handlers are always all-or-nothing. */
    @Override
    default boolean atomic() {
        return true;
    }

    /** Never called for a whole-file handler — the framework calls {@link #processFile} instead. */
    @Override
    default RowOutcome process(Long companyId, ImportRow row, ImportMode mode, ImportContext ctx) {
        throw new IllegalStateException("A whole-file import cannot process a single row.");
    }
}
