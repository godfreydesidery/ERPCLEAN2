package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.PosExchangeDto;
import com.erp.modules.sales.domain.dto.PosExchangeRequest;

/** Exchange at the till (ADR-0080): an item return and a new sale in one transaction. */
public interface PosExchangeService {

    /**
     * Takes the items back and rings the new sale, on one till session, all or nothing: when the new
     * sale is refused (no stock, no price, not enough money) the return is not recorded either.
     *
     * <p>Every rule of {@link PosSaleReturnService#returnItems} and of
     * {@link PosSaleService#processTillSale} applies unchanged. The refund is a cash payout and the
     * new sale takes it back in as cash, so the drawer moves only by the difference.
     *
     * @param idempotencyKey the till's {@code Idempotency-Key}; the same key answers with the original
     *                       exchange. May be null.
     */
    PosExchangeDto exchange(String invoiceUid, String idempotencyKey, PosExchangeRequest request);
}
