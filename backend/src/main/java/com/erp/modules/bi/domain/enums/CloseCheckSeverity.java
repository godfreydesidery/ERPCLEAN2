package com.erp.modules.bi.domain.enums;

/** How a period-close pre-check item reads (G-32): advisory only — none of them blocks a close. */
public enum CloseCheckSeverity {
    /** Nothing to do. */
    OK,
    /** Something in the period may be missing from, or wrong in, the books. */
    WARNING,
    /** Worth knowing, or the check could not be run. */
    INFO
}
