package com.erp.modules.sales.domain.enums;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * The likely reason a product's margin is negative (issue #598). Margin is the sale without VAT,
 * less the cost; a cost typed with its VAT makes a normal sale look like a loss.
 */
public enum MarginNote {
    GIVEN_FREE("given free"),
    /** Not below cost once VAT is added back: the cost was typed with VAT, or no VAT is really due. */
    COST_MAY_INCLUDE_VAT("cost may include VAT"),
    BELOW_COST("sold below cost");

    /** Printed on every report that shows a margin. */
    public static final String BASIS = "Margin = sales without VAT, less cost";

    private final String label;

    MarginNote(String label) {
        this.label = label;
    }

    /** Null when the margin is unknown, not negative, or negative only because of returns. */
    public static MarginNote of(BigDecimal margin, BigDecimal vat, BigDecimal gross) {
        if (margin == null || margin.signum() >= 0) {
            return null;
        }
        if (gross == null || gross.signum() == 0) {
            return GIVEN_FREE;
        }
        if (gross.signum() < 0) {
            return null; // more was returned than sold: not a pricing problem
        }
        return vat != null && vat.signum() > 0 && margin.add(vat).signum() >= 0
                ? COST_MAY_INCLUDE_VAT : BELOW_COST;
    }

    /** "Negative margins: given free (1), cost may include VAT (3)", or null when there are none. */
    public static String summary(List<MarginNote> notes) {
        List<String> parts = new ArrayList<>();
        for (MarginNote note : values()) {
            long count = notes.stream().filter(n -> n == note).count();
            if (count > 0) {
                parts.add(note.label + " (" + count + ")");
            }
        }
        return parts.isEmpty() ? null : "Negative margins: " + String.join(", ", parts);
    }
}
