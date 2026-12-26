package com.erp.modules.stock.service;

import com.erp.modules.stock.domain.dto.StockWriteOffDto;
import com.erp.modules.stock.domain.dto.StockWriteOffRequest;
import com.erp.modules.stock.domain.dto.WriteOffClaimRequest;

/** Stock write-offs (ADR-0083 D-6). */
public interface StockWriteOffService {

    StockWriteOffDto create(StockWriteOffRequest request);

    StockWriteOffDto update(String uid, StockWriteOffRequest request);

    StockWriteOffDto submit(String uid);

    StockWriteOffDto cancel(String uid);

    StockWriteOffDto approve(String uid, String note);

    StockWriteOffDto reject(String uid, String note);

    StockWriteOffDto claim(String uid, WriteOffClaimRequest request);
}
