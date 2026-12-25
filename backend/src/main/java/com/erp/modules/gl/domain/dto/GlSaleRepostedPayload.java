package com.erp.modules.gl.domain.dto;

/**
 * Outbox payload of {@code GL.SALE.REPOSTED}: a failed sale, sale-void or POS item-return posting
 * now has its journal. {@code mirror} says which cash-book mirror applies.
 *
 * @param mirror         {@code SALE}, {@code SALE_VOID}, {@code SALE_RETURN} or {@code POS_CASH_VARIANCE}
 * @param sourceRef      the invoice uid (sale / void) or the return uid (item return)
 * @param documentNumber human-readable document number; nullable
 * @param journalUid     the journal entry that is now posted; nullable
 */
public record GlSaleRepostedPayload(
        String mirror,
        String sourceRef,
        String documentNumber,
        String journalUid,
        Long companyId,
        Long branchId
) {
    public static final String SALE = "SALE";
    public static final String SALE_VOID = "SALE_VOID";
    public static final String SALE_RETURN = "SALE_RETURN";
    /**
     * A POS till cash journal (source type POS_VARIANCE - e.g. a late offline sale's cash reclass,
     * ADR-0076) that waited in Posting Exceptions and is now posted: the cash book writes the
     * POS_VARIANCE row it missed. {@code sourceRef} is the invoice / session uid the journal was
     * posted under; {@code documentNumber} is the journal description (used as the memo).
     */
    public static final String POS_CASH_VARIANCE = "POS_CASH_VARIANCE";
}
