package com.erp.modules.iam.service;

import com.erp.platform.common.api.ConflictException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Validation for a tenant's web UI brand colour (V118).
 *
 * <p>The colour fills primary buttons, the brand mark and the active-menu accent, all of which carry
 * WHITE text or icons. So besides the {@code #rrggbb} shape (the column's CHECK constraint states the
 * same), it must be dark enough for white on top of it to meet WCAG 2.1 AA for normal text, 4.5:1 -
 * the app ships AA and a pale brand colour would quietly break every primary button.
 */
final class BrandColors {

    /** WCAG 2.1 AA, normal-size text. */
    static final double MIN_CONTRAST_WITH_WHITE = 4.5;

    private static final Pattern HEX = Pattern.compile("^#[0-9a-fA-F]{6}$");

    private BrandColors() {
    }

    /**
     * Null, empty and whitespace-only mean "use the product default" and return null. Anything else
     * is trimmed, checked and returned lower-case.
     *
     * @throws ConflictException with a user-safe message when the value is malformed or too light
     */
    static String normalise(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.strip();
        if (!HEX.matcher(value).matches()) {
            throw new ConflictException("Enter the brand colour as # followed by six hex digits, "
                    + "for example #2563eb.");
        }
        value = value.toLowerCase(Locale.ROOT);
        if (contrastWithWhite(value) < MIN_CONTRAST_WITH_WHITE) {
            throw new ConflictException("That colour is too light for white button text. "
                    + "Choose a darker shade.");
        }
        return value;
    }

    /** WCAG contrast ratio of white against {@code #rrggbb}. */
    static double contrastWithWhite(String hex) {
        double l = luminance(hex);
        return 1.05 / (l + 0.05);
    }

    private static double luminance(String hex) {
        int rgb = Integer.parseInt(hex.substring(1), 16);
        return 0.2126 * channel((rgb >> 16) & 0xff)
                + 0.7152 * channel((rgb >> 8) & 0xff)
                + 0.0722 * channel(rgb & 0xff);
    }

    private static double channel(int c) {
        double s = c / 255.0;
        return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }
}
