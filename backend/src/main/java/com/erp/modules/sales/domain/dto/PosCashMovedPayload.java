package com.erp.modules.sales.domain.dto;

/**
 * Outbox payload for {@code POS.CASH.MOVED} (gap review wave 3, ARC-08): a POS till payout /
 * expense or a session over/short has just been posted to the GL, in the same transaction as this
 * event. The cash book reads the posted journal back by {@code journalEntryUid} and mirrors its
 * cash leg — the payload carries no amounts, so the cash row can never disagree with the ledger.
 *
 * @param kind            {@code PAYOUT} (cash out of the till), {@code VARIANCE} (over/short) or
 *                        {@code VARIANCE_REVERSAL}
 * @param sourceUid       the payout uid (PAYOUT) or the session uid (VARIANCE)
 * @param journalEntryUid the GL entry just posted for it
 * @param memo            human-readable line for the cash book, e.g. "Till payout POS-0003"
 */
public record PosCashMovedPayload(
        String kind,
        String sourceUid,
        String journalEntryUid,
        String memo
) {
    public static final String KIND_PAYOUT   = "PAYOUT";
    public static final String KIND_VARIANCE = "VARIANCE";
    /** ADR-0084: cash between the drawer and the safe; the cash book shows it as a transfer. */
    public static final String KIND_TRANSFER = "TRANSFER";
    /**
     * A late offline sale was voided and its cash reclass journal reversed (ADR-0076): the cash
     * book mirrors the reversal journal's cash leg and links it to the reclass row.
     */
    public static final String KIND_VARIANCE_REVERSAL = "VARIANCE_REVERSAL";
}
