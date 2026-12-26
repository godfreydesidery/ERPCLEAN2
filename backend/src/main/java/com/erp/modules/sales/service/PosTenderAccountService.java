package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.PosTenderAccountDto;
import com.erp.modules.sales.domain.dto.SetPosTenderAccountRequest;
import com.erp.modules.sales.domain.enums.TenderType;
import java.util.List;
import java.util.Optional;

/** Card, mobile money and cheque takings to their own accounts (ADR-0077, #491). */
public interface PosTenderAccountService {

    List<PosTenderAccountDto> list(Long companyId);

    PosTenderAccountDto set(SetPosTenderAccountRequest request);

    /** Removes one setting; that scope falls back to the next wider one, or to Cash. */
    void clear(String uid);

    /**
     * The account to save on a till payment: the one the till named, if it is an active account of
     * this company, else the most specific setting. Empty = post to Cash, as before. Never throws
     * over the settings: the customer is at the till.
     */
    Optional<Long> accountFor(Long companyId, Long branchId, Long tillId, TenderType tender,
                              Long namedByTill);

    /**
     * As {@link #accountFor}, for a receipt, which takes an account uid and refuses an account it
     * cannot post to. Such an account is answered as empty, so the payment is still taken.
     */
    Optional<String> receiptAccountUidFor(Long companyId, Long branchId, Long tillId,
                                          TenderType tender);
}
