package com.erp.modules.sales.domain.exception;

/**
 * A credit sale refused at finalise because it would take the customer over their credit limit
 * (ADR-0014 D-9), carrying a machine-readable code so a till can offer the remedy — a manager
 * step-up for {@code SALES.CREDIT.OVERRIDE} — without reading the sentence (G-44).
 *
 * <p>Extends {@link IllegalStateException} on purpose: finalise threw exactly that type for this
 * refusal before G-44, so every existing handler (the web invoice screen's error mapping, the POS
 * sale's REJECTED re-badging) treats it as it always did. The code is additive.
 *
 * <p>The message stays the user-facing sentence from {@code CreditExposureCalculator} — friendly,
 * naming the limit and the shortfall, and free of ids and permission codes.
 */
public class CreditLimitException extends IllegalStateException {

    /** Over the limit; a manager who holds {@code SALES.CREDIT.OVERRIDE} may approve it. */
    public static final String LIMIT_EXCEEDED = "CREDIT_LIMIT_EXCEEDED";

    /** The account is on hold (ADR-0084 C-3); the same approval lifts it. */
    public static final String ON_HOLD = "CREDIT_ON_HOLD";

    /** An approval was sent but did not check out (wrong person, no authority, inactive). */
    public static final String APPROVAL_REFUSED = "CREDIT_APPROVAL_REFUSED";

    private final String code;

    public CreditLimitException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
