package com.erp.modules.ap.service;

import com.erp.modules.ap.domain.dto.SetApOpeningBalanceRequest;
import com.erp.modules.ap.domain.dto.SupplierBillDto;

public interface ApOpeningBalanceService {

    /**
     * Enter an AP opening balance for a supplier. Creates a bill (source=OPENING_BALANCE),
     * posts DR OPENING_BALANCE_EQUITY / CR AP-control synchronously. AP.OPENING.SET.
     */
    SupplierBillDto setOpeningBalance(SetApOpeningBalanceRequest req);

    /**
     * G-52 open-items import: the same opening bill as {@link #setOpeningBalance}, with the GL leg
     * optional. {@code postToGl=false} is used once an opening trial balance has been imported —
     * the TB then already holds the AP control balance, so a second DR Opening Balance Equity /
     * CR AP posting would double it. The caller (the import) checks the tie afterwards.
     */
    SupplierBillDto importOpeningItem(SetApOpeningBalanceRequest req, boolean postToGl);
}
