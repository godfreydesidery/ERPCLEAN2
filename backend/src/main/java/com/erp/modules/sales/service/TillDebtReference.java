package com.erp.modules.sales.service;

/**
 * G-44: the reference a till stamps on a customer receipt it takes in CASH, so the session can
 * find the cash it took for debts when it works out what the drawer should hold.
 *
 * <p>Stored in {@code ar_receipts.bank_reference} (VARCHAR 80) — no schema change. Session numbers
 * are unique per company ({@code uq_pos_session_company_number}), so the reference names exactly
 * one session, and it reads sensibly on the AR receipts list ("Till session POS-000123").
 */
public final class TillDebtReference {

    private static final String PREFIX = "Till session ";

    private TillDebtReference() {
    }

    /** The reference for receipts taken in cash on the session numbered {@code sessionNumber}. */
    public static String of(String sessionNumber) {
        return PREFIX + (sessionNumber == null ? "" : sessionNumber.strip());
    }
}
