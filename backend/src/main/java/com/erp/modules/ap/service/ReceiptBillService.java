package com.erp.modules.ap.service;

import com.erp.modules.ap.domain.dto.BillReceiptRequest;
import com.erp.modules.ap.domain.dto.SupplierBillDto;
import java.util.List;

/** The supplier's bill for a goods receipt, entered and matched in one step (ADR-0093). */
public interface ReceiptBillService {

    /** Invoice numbers of the bills already entered for the receipt; empty when it is not billed. */
    List<String> billsFor(String goodsReceiptUid);

    /** Enters the bill for every line of the receipt and runs the match. */
    SupplierBillDto billReceipt(BillReceiptRequest req);
}
