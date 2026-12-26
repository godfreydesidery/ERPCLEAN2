package com.erp.api;

import com.erp.modules.sales.domain.dto.CancelVoucherRequest;
import com.erp.modules.sales.domain.dto.VoucherRowDto;
import com.erp.modules.sales.service.GiftVoucherService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The office list of gift and refund vouchers (ADR-0086). */
@RestController
@RequestMapping("/api/v1/sales-vouchers")
public class SalesVoucherController {

    private static final int MAX_PAGE = 200;

    private final GiftVoucherService vouchers;

    public SalesVoucherController(GiftVoucherService vouchers) {
        this.vouchers = vouchers;
    }

    @GetMapping
    @PreAuthorize("hasPermission('SALES.VOUCHER.MANAGE')")
    public ApiResponse<List<VoucherRowDto>> list(@RequestParam Long companyId,
                                                 @RequestParam(required = false) String status,
                                                 @RequestParam(required = false) String q,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        Page<VoucherRowDto> found = vouchers.list(companyId, status, q,
                PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE)));
        return ApiResponse.ok(found.getContent(), PageMeta.from(found));
    }

    @PostMapping("/uid/{uid}/cancel")
    @PreAuthorize("hasPermission('SALES.VOUCHER.MANAGE')")
    public VoucherRowDto cancel(@PathVariable String uid,
                                @Valid @RequestBody CancelVoucherRequest req) {
        return vouchers.cancel(uid, req.reason());
    }
}
