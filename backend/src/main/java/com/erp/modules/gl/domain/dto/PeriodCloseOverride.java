package com.erp.modules.gl.domain.dto;

import java.util.List;

/**
 * A period closed despite open pre-close warnings (G-32 "Close anyway"). Carried into the close so
 * the reason and the warnings present at that moment are written to the period's audit row.
 *
 * @param reason   what the user typed (required, already trimmed and length-checked)
 * @param warnings the pre-close warnings as shown to the user at the moment of closing
 */
public record PeriodCloseOverride(String reason, List<String> warnings) {
    public PeriodCloseOverride {
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}
