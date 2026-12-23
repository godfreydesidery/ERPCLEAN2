package com.erp.modules.gl.domain.dto;

/**
 * Outbox payload of {@code GL.SALE.REPOSTED}: a failed sale, sale-void or POS item-return posting
 * now has its journal. {@code mirror} says which cash-book mirror applies.
 *
 * @param mirror         {@code SALE}, {@code SALE_VOID} or {@code SALE_RETURN}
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
}
