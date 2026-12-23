package com.erp.platform.bulk;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Per-run scratchpad handed to every {@link BulkImportHandler#process} call of a single upload, so a
 * handler can see across the rows of THIS file — e.g. to reject a barcode claimed twice in the same
 * sheet before it ever reaches the database. Created fresh per run by {@link BulkImportService};
 * never shared between requests (so it needs no synchronisation).
 *
 * <p>It also carries the upload's {@link ImportOption} values ({@link #param}) and collects
 * file-level notes ({@link #addNote}) that the report shows above the row table (G-52).
 */
public final class ImportContext {

    private final Map<String, Set<String>> claims = new HashMap<>();
    private final Map<String, String> params;
    private final List<String> notes = new ArrayList<>();

    public ImportContext() {
        this(Map.of());
    }

    public ImportContext(Map<String, String> params) {
        this.params = params == null ? Map.of() : Map.copyOf(withoutNulls(params));
    }

    /**
     * A run-scoped mutable set for a {@code namespace} (e.g. {@code "barcode"}). Use
     * {@code claimSet(ns).add(value)} — a {@code false} return means the value already appeared
     * earlier in this file.
     */
    public Set<String> claimSet(String namespace) {
        return claims.computeIfAbsent(namespace, k -> new HashSet<>());
    }

    /** The trimmed value of an upload option, or "" when absent/blank. */
    public String param(String key) {
        String v = params.get(key);
        return v == null ? "" : v.trim();
    }

    /** True when an upload option is a yes value ({@code true}, {@code yes}, {@code y}, {@code 1}). */
    public boolean flag(String key) {
        String v = param(key).toLowerCase(java.util.Locale.ROOT);
        return v.equals("true") || v.equals("yes") || v.equals("y") || v.equals("1") || v.equals("on");
    }

    public Map<String, String> params() {
        return params;
    }

    /** Record a user-safe, file-level note for the report (e.g. how the GL and sub-ledger tie). */
    public void addNote(String note) {
        if (note != null && !note.isBlank() && !notes.contains(note)) {
            notes.add(note);
        }
    }

    public List<String> notes() {
        return Collections.unmodifiableList(notes);
    }

    private static Map<String, String> withoutNulls(Map<String, String> in) {
        Map<String, String> out = new HashMap<>();
        in.forEach((k, v) -> {
            if (k != null && v != null) {
                out.put(k, v);
            }
        });
        return out;
    }
}
