package com.erp.modules.sales.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Body of {@code POST /api/v1/pos/sales/uid/{invoiceUid}/exchanges} (ADR-0080): the items coming back
 * and the new sale that replaces them, saved together or not at all.
 *
 * @param items the return, exactly as for a plain return
 * @param sale  the new sale, exactly as for {@code POST /pos/sales}, on the same till session. Its
 *              {@code tenders} carry only what the customer PAYS ON TOP: the refund is counted
 *              towards the new sale by the server. Leave them empty when nothing more is due.
 */
public record PosExchangeRequest(
        @NotNull @Valid PosSaleReturnRequest items,
        @NotNull @Valid PosSaleRequest sale
) {
}
