package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.PosQuoteDto;
import com.erp.modules.sales.domain.dto.PosQuoteRequest;

/** ADR-0086: what the basket on a till would cost. */
public interface PosQuoteService {

    PosQuoteDto quote(PosQuoteRequest request);

    /** The offers a till may apply at the caller's branch while it has no connection. */
    com.erp.modules.products.domain.dto.PosOffersDto offlineOffers(Long companyId);
}
