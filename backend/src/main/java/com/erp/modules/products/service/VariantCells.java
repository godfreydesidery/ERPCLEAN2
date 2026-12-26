package com.erp.modules.products.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The "Variant Group" and "Variant Attributes" cells of the product import (#489), read into names.
 * The attribute text is {@code Name=Value} pairs separated by semicolons.
 *
 * @param values attribute name to value, in the order written
 */
record VariantCells(String group, Map<String, String> values) {

    private static final int MAX_GROUP = 160;
    private static final int MAX_NAME = 40;
    private static final int MAX_ATTRIBUTES = 4;
    private static final String EXAMPLE = "Colour=Black; Storage=128GB";

    static VariantCells parse(String group, String attributes) {
        if (group.isBlank() || attributes.isBlank()) {
            throw new IllegalArgumentException(
                    "Fill in both 'Variant Group' and 'Variant Attributes', or leave both blank.");
        }
        if (group.trim().length() > MAX_GROUP) {
            throw new IllegalArgumentException(
                    "'Variant Group' is too long (max " + MAX_GROUP + " characters).");
        }
        Map<String, String> values = new LinkedHashMap<>();
        Map<String, String> seen = new LinkedHashMap<>();
        for (String part : attributes.split(";")) {
            if (part.isBlank()) {
                continue;
            }
            int at = part.indexOf('=');
            String name = at < 0 ? "" : part.substring(0, at).trim();
            String value = at < 0 ? "" : part.substring(at + 1).trim();
            if (name.isEmpty() || value.isEmpty() || value.indexOf('=') >= 0) {
                throw malformed();
            }
            if (name.length() > MAX_NAME || value.length() > MAX_NAME) {
                throw new IllegalArgumentException("In 'Variant Attributes', a name or value is "
                        + "longer than " + MAX_NAME + " characters.");
            }
            if (seen.put(name.toLowerCase(Locale.ROOT), name) != null) {
                throw new IllegalArgumentException(
                        "'Variant Attributes' names " + name + " more than once.");
            }
            values.put(name, value);
        }
        if (values.isEmpty()) {
            throw malformed();
        }
        if (values.size() > MAX_ATTRIBUTES) {
            throw new IllegalArgumentException(
                    "A variant group can vary by " + MAX_ATTRIBUTES + " attributes at most.");
        }
        return new VariantCells(group.trim(), Collections.unmodifiableMap(values));
    }

    private static IllegalArgumentException malformed() {
        return new IllegalArgumentException(
                "Write 'Variant Attributes' like this: " + EXAMPLE + ".");
    }
}
