package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.SellVoucherRequest;
import com.erp.modules.sales.domain.dto.SoldVoucherDto;
import com.erp.modules.sales.domain.dto.VoucherCheckDto;
import com.erp.modules.sales.domain.dto.VoucherRowDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Selling, looking up and cancelling gift vouchers (ADR-0086). */
public interface GiftVoucherService {

    SoldVoucherDto sell(String idempotencyKey, SellVoucherRequest req);

    VoucherCheckDto check(String code);

    Page<VoucherRowDto> list(Long companyId, String status, String q, Pageable pageable);

    VoucherRowDto cancel(String uid, String reason);
}
