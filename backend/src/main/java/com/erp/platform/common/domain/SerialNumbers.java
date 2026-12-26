package com.erp.platform.common.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The one spelling of an IMEI / serial number (ADR-0078): trimmed and upper case. Every write and
 * every lookup goes through here, so a number typed in lower case finds the unit that was scanned.
 * The messages are user-facing.
 */
public final class SerialNumbers {

    /** Width of every {@code serial_number} column. */
    public static final int MAX_LENGTH = 80;

    private SerialNumbers() {
    }

    /** Trimmed and upper case; null when blank. */
    public static String normalise(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.strip().toUpperCase(Locale.ROOT);
        return s.isEmpty() ? null : s;
    }

    /** The numbers in one spelling, blanks dropped; a repeated or over-long number is refused. */
    public static List<String> clean(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String r : raw) {
            String s = normalise(r);
            if (s == null) {
                continue;
            }
            if (s.length() > MAX_LENGTH) {
                throw new IllegalArgumentException(
                        "An IMEI / serial number can have at most " + MAX_LENGTH + " characters.");
            }
            if (!seen.add(s)) {
                throw new IllegalArgumentException(
                        "IMEI / serial number " + s + " is entered more than once.");
            }
        }
        return new ArrayList<>(seen);
    }

    /**
     * Refuses unless there is exactly one number per base unit. {@code cleaned} is the result of
     * {@link #clean}.
     */
    public static void requireOnePerUnit(String productName, BigDecimal qtyInBase,
                                         List<String> cleaned) {
        BigDecimal qty = qtyInBase == null ? BigDecimal.ZERO : qtyInBase.stripTrailingZeros();
        if (qty.scale() > 0) {
            throw new IllegalArgumentException(productName
                    + " is tracked by IMEI / serial number, so its quantity must be a whole number.");
        }
        if (qty.compareTo(BigDecimal.valueOf(cleaned.size())) != 0) {
            throw new IllegalArgumentException("Enter the IMEI / serial number for each unit of "
                    + productName + ": " + qty.toPlainString() + " needed, " + cleaned.size()
                    + " entered.");
        }
    }
}
