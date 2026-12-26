package com.erp.api;

import com.erp.modules.sales.domain.dto.CheckVoucherRequest;
import com.erp.modules.sales.domain.dto.PosRewardsDto;
import com.erp.modules.sales.domain.dto.PosSaleConflictDto;
import com.erp.modules.sales.domain.dto.SellVoucherRequest;
import com.erp.modules.sales.domain.dto.SoldVoucherDto;
import com.erp.modules.sales.domain.dto.VoucherCheckDto;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.sales.service.GiftVoucherService;
import com.erp.modules.sales.service.RewardsService;
import com.erp.platform.common.api.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** What the till needs for points and vouchers (ADR-0086). */
@RestController
@RequestMapping("/api/v1/pos")
public class PosVoucherController {

    private final GiftVoucherService vouchers;
    private final RewardsService rewards;

    public PosVoucherController(GiftVoucherService vouchers, RewardsService rewards) {
        this.vouchers = vouchers;
        this.rewards = rewards;
    }

    @GetMapping("/rewards")
    @PreAuthorize("hasPermission('POS.SALE.CREATE')")
    public PosRewardsDto rewards(@RequestParam Long companyId,
                                 @RequestParam(required = false) Long customerId) {
        return rewards.forTill(companyId, customerId);
    }

    @PostMapping("/vouchers")
    @PreAuthorize("hasPermission('POS.VOUCHER.SELL')")
    public SoldVoucherDto sell(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody SellVoucherRequest req) {
        return vouchers.sell(idempotencyKey, req);
    }

    @PostMapping("/vouchers/check")
    @PreAuthorize("hasPermission('POS.SALE.CREATE')")
    public VoucherCheckDto check(@Valid @RequestBody CheckVoucherRequest req) {
        return vouchers.check(req.code());
    }

    @ExceptionHandler(PosSaleFlowException.class)
    public ResponseEntity<ApiResponse<PosSaleConflictDto>> handlePosSaleFlow(PosSaleFlowException ex) {
        return RestaurantOrderController.posSaleFlow(ex);
    }
}
