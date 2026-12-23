package com.erp.modules.cashbank.service;

import com.erp.modules.gl.domain.dto.GlSaleRepostedPayload;
import com.erp.modules.cashbank.domain.enums.CashTxnType;

/**
 * The one mapping from a {@code GL.SALE.REPOSTED} mirror kind to the cash-book mirror call, shared
 * by the outbox handler (a re-post done now) and the catch-up (re-posts done before the handler
 * existed), so both write exactly the same rows. Static on purpose: it must call the mirror through
 * its Spring proxy (each mirror method is its own {@code REQUIRES_NEW} transaction), which the
 * caller passes in.
 */
public final class CashBookRepostMirroring {

    private CashBookRepostMirroring() {}

    /**
     * @return rows written; 0 when already mirrored or no cash/bank line; -1 when the journal is not
     *         in the ledger
     * @throws IllegalStateException for an unknown mirror kind
     */
    public static int mirror(CashBookJournalMirror mirror, String kind, Long companyId,
                             Long branchId, String sourceRef, String documentNumber,
                             String journalUid) {
        return switch (kind) {
            case GlSaleRepostedPayload.SALE ->
                    mirror.mirrorSale(companyId, branchId, sourceRef, documentNumber);
            case GlSaleRepostedPayload.SALE_VOID ->
                    mirror.mirrorSaleVoid(companyId, branchId, sourceRef, documentNumber);
            case GlSaleRepostedPayload.SALE_RETURN ->
                    mirror.mirrorSaleReturn(companyId, branchId, sourceRef, documentNumber);
            case GlSaleRepostedPayload.POS_CASH_VARIANCE -> mirror.mirrorPosCash(companyId,
                    branchId, CashTxnType.POS_VARIANCE, sourceRef, journalUid, documentNumber);
            default -> throw new IllegalStateException("Unknown cash-book mirror " + kind);
        };
    }
}
