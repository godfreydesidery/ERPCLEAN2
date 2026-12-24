package com.erp.platform.bulk;

import java.util.List;

/**
 * A setting that applies to a whole upload rather than to one row (G-52) — e.g. the go-live date of
 * an opening trial balance. The wizard renders it as a form field above the upload and sends it with
 * the file as a multipart form field named {@link #key}; handlers read it via
 * {@link ImportContext#param(String)}.
 *
 * @param key     form-field name (stable, camelCase)
 * @param label   the field label shown in the wizard
 * @param type    how the wizard renders it
 * @param required whether the upload is refused without it
 * @param help    one-sentence hint under the field
 * @param choices the closed value set for {@link Type#CHOICE}; null otherwise
 */
public record ImportOption(String key, String label, Type type, boolean required, String help,
                           List<String> choices) {

    /** How the wizard renders the option. */
    public enum Type { DATE, TEXT, BOOLEAN, CHOICE }

    public static ImportOption date(String key, String label, boolean required, String help) {
        return new ImportOption(key, label, Type.DATE, required, help, null);
    }

    public static ImportOption text(String key, String label, boolean required, String help) {
        return new ImportOption(key, label, Type.TEXT, required, help, null);
    }

    public static ImportOption flag(String key, String label, String help) {
        return new ImportOption(key, label, Type.BOOLEAN, false, help, null);
    }

    public static ImportOption choice(String key, String label, boolean required, String help,
                                      List<String> choices) {
        return new ImportOption(key, label, Type.CHOICE, required, help, choices);
    }
}
