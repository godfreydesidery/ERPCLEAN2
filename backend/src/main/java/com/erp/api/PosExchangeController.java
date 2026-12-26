package com.erp.api;

import com.erp.modules.sales.domain.dto.PosExchangeDto;
import com.erp.modules.sales.domain.dto.PosExchangeRequest;
import com.erp.modules.sales.domain.dto.PosSaleConflictDto;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.sales.service.PosExchangeService;
import com.erp.platform.common.api.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exchange at the till (ADR-0080): an item return and a new sale, saved together or not at all.
 *
 * <p>Gate: the item return's ({@code POS.SALE.VOID} or {@code SALES.INVOICE.VOID}, see
 * {@link PosSaleReturnController}) <em>and</em> {@code POS.SALE.CREATE}, all scoped to the original
 * sale's company. The supervisor approval is re-verified in the service. No new permission codes.
 */
@RestController
@RequestMapping("/api/v1/pos")
public class PosExchangeController {

    private final PosExchangeService exchangeService;

    public PosExchangeController(PosExchangeService exchangeService) {
        this.exchangeService = exchangeService;
    }

    /**
     * Exchange items. Reuse the SAME {@code Idempotency-Key} on a retry: the original exchange is
     * answered instead of a second one.
     *
     * <p>201 with the return, the new sale and the cash to hand over. When the return is refused the
     * status is the item return's (409/403/400); when the new sale is refused it is the sale's
     * ({@link #handlePosSaleFlow}). Nothing is saved on any of them.
     */
    @PostMapping("/sales/uid/{uid}/exchanges")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#uid,'invoice','POS.SALE.CREATE')"
            + " and (@perm.scoped(#uid,'invoice','POS.SALE.VOID')"
            + " or @perm.scoped(#uid,'invoice','SALES.INVOICE.VOID'))")
    public PosExchangeDto exchange(
            @PathVariable String uid,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody PosExchangeRequest request) {
        return exchangeService.exchange(uid, idempotencyKey, request);
    }

    /**
     * The new sale's refusals, with the same machine-readable outcome as a plain POS sale
     * ({@link PosSaleController#handlePosSaleFlow}): 409 in flight, 422 refused, 410 stale.
     */
    @ExceptionHandler(PosSaleFlowException.class)
    public ResponseEntity<ApiResponse<PosSaleConflictDto>> handlePosSaleFlow(PosSaleFlowException ex) {
        HttpStatus status = switch (ex.getStatus()) {
            case IN_FLIGHT    -> HttpStatus.CONFLICT;
            case REJECTED     -> HttpStatus.UNPROCESSABLE_ENTITY;
            case STALE_REPLAY -> HttpStatus.GONE;
        };
        var body = new ApiResponse<>(
                new PosSaleConflictDto(ex.getStatus(), ex.getMessage(), ex.getErrorCode()),
                List.of(ex.getMessage()),
                null);
        return ResponseEntity.status(status)
                .header(PosSaleController.POS_SALE_STATUS_HEADER, ex.getStatus().name())
                .body(body);
    }
}
