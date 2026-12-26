package com.erp.platform.common.domain;

import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Old pharmacy tills wrote "Patient: … | Prescriber: … | Rx: …" into a sale's notes. Those parts are
 * hidden on the way out (ADR-0087); the stored text is never changed.
 */
public final class PatientNotes {

    private static final Pattern PART = Pattern.compile("(?is)^\\s*(patient|prescriber|rx)\\s*:.*");

    private PatientNotes() {
    }

    /** The notes without patient text; the same string when there is none; null when nothing is left. */
    public static String strip(String notes) {
        if (notes == null) {
            return null;
        }
        String[] parts = notes.split("\\|", -1);
        if (Arrays.stream(parts).noneMatch(p -> PART.matcher(p).matches())) {
            return notes;
        }
        String rest = Arrays.stream(parts)
                .filter(p -> !PART.matcher(p).matches())
                .map(String::strip)
                .filter(p -> !p.isEmpty())
                .collect(Collectors.joining(" | "));
        return rest.isEmpty() ? null : rest;
    }
}
